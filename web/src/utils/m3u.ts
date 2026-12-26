import { Channel, SecurityReport } from '../types';
import { analyzeUrlSecurity } from './security';

export interface ParsedChannel {
  name: string;
  url: string;
  logoUrl: string;
  groupTitle: string;
  tvgId: string;
  userAgent: string;
  referrer: string;
  rawExtinf: string;
  securityReport: SecurityReport;
}

export interface M3uParseResult {
  channels: ParsedChannel[];
  warnings: string[];
  errorMessage?: string;
}

const ATTR_REGEX = /([A-Za-z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))/g;

function findTitleCommaIndex(line: string): number {
  let inDouble = false;
  let inSingle = false;
  for (let i = 0; i < line.length; i++) {
    const ch = line[i];
    if (ch === '"' && !inSingle) inDouble = !inDouble;
    else if (ch === "'" && !inDouble) inSingle = !inSingle;
    else if (ch === ',' && !inDouble && !inSingle) return i;
  }
  return -1;
}

function extractAttributes(meta: string): Record<string, string> {
  const map: Record<string, string> = {};
  ATTR_REGEX.lastIndex = 0;
  let m: RegExpExecArray | null;
  while ((m = ATTR_REGEX.exec(meta)) !== null) {
    const key = m[1].toLowerCase();
    const val = m[2] || m[3] || m[4] || '';
    map[key] = val.trim();
  }
  return map;
}

function splitPipeHeaders(line: string): { url: string; ua: string; ref: string } {
  const idx = line.indexOf('|');
  if (idx < 0) return { url: line.trim(), ua: '', ref: '' };
  const url = line.slice(0, idx).trim();
  const query = line.slice(idx + 1);
  let ua = '';
  let ref = '';
  for (const pair of query.split('&')) {
    const eq = pair.indexOf('=');
    const k = (eq >= 0 ? pair.slice(0, eq) : pair).trim().toLowerCase();
    const v = (eq >= 0 ? pair.slice(eq + 1) : '').trim();
    if (k === 'user-agent' || k === 'http-user-agent') ua = v;
    if (k === 'referer' || k === 'referrer' || k === 'http-referer' || k === 'http-referrer') ref = v;
  }
  return { url, ua, ref };
}

export function parseM3u(rawContent: string): M3uParseResult {
  const cleaned = rawContent.replace(/^\uFEFF/, '').trim();
  if (!cleaned) {
    return { channels: [], warnings: [], errorMessage: 'O conteúdo da playlist está vazio.' };
  }

  const head = cleaned.slice(0, 512).toLowerCase();
  if (head.includes('<!doctype html') || head.includes('<html')) {
    return {
      channels: [],
      warnings: [],
      errorMessage: 'O link retornou uma página HTML em vez de uma playlist M3U válida.',
    };
  }

  const lines = cleaned.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
  const hasExtM3u = lines[0]?.toUpperCase().startsWith('#EXTM3U');
  const hasAnyStream = lines.some((l) => l.toUpperCase().startsWith('#EXTINF') || l.includes('://'));

  if (!hasExtM3u && !hasAnyStream) {
    return {
      channels: [],
      warnings: [],
      errorMessage: 'Formato inválido: cabeçalho #EXTM3U ou links de transmissão não encontrados.',
    };
  }

  const channels: ParsedChannel[] = [];
  const warnings: string[] = [];

  let pendingName = '';
  let pendingLogo = '';
  let pendingGroup = '';
  let pendingTvgId = '';
  let pendingUa = '';
  let pendingRef = '';
  let pendingExtinf = '';
  let pendingHeaders: string[] = [];

  const reset = () => {
    pendingName = '';
    pendingLogo = '';
    pendingGroup = '';
    pendingTvgId = '';
    pendingUa = '';
    pendingRef = '';
    pendingExtinf = '';
    pendingHeaders = [];
  };

  for (const line of lines) {
    const upper = line.toUpperCase();
    if (upper.startsWith('#EXTM3U')) {
      continue;
    } else if (upper.startsWith('#EXTINF')) {
      if (pendingExtinf) reset();
      pendingExtinf = line;
      const commaIdx = findTitleCommaIndex(line);
      const meta = commaIdx >= 0 ? line.slice(0, commaIdx) : line;
      const title = commaIdx >= 0 ? line.slice(commaIdx + 1).trim() : '';
      const attrs = extractAttributes(meta);
      pendingTvgId = attrs['tvg-id'] || '';
      pendingLogo = attrs['tvg-logo'] || attrs['logo'] || '';
      pendingGroup = attrs['group-title'] || '';
      pendingUa = attrs['http-user-agent'] || attrs['user-agent'] || '';
      pendingRef = attrs['http-referrer'] || attrs['http-referer'] || '';
      pendingName = title || attrs['tvg-name'] || '';
    } else if (upper.startsWith('#EXTGRP:')) {
      const grp = line.slice(8).trim();
      if (!pendingGroup && grp) pendingGroup = grp;
    } else if (upper.startsWith('#EXTVLCOPT:')) {
      pendingHeaders.push(line);
      const opt = line.slice(11).trim();
      const eq = opt.indexOf('=');
      if (eq >= 0) {
        const k = opt.slice(0, eq).trim().toLowerCase();
        const v = opt.slice(eq + 1).trim();
        if (k === 'http-user-agent' && v) pendingUa = v;
        if ((k === 'http-referrer' || k === 'http-referer') && v) pendingRef = v;
      }
    } else if (upper.startsWith('#EXTHTTP:')) {
      pendingHeaders.push(line);
      try {
        const obj = JSON.parse(line.slice(9).trim());
        if (obj['User-Agent'] || obj['user-agent']) pendingUa = obj['User-Agent'] || obj['user-agent'];
        if (obj['Referer'] || obj['Referrer']) pendingRef = obj['Referer'] || obj['Referrer'];
      } catch {
        // ignore invalid JSON
      }
    } else if (line.startsWith('#')) {
      continue;
    } else {
      const { url, ua, ref } = splitPipeHeaders(line);
      if (url.includes('://')) {
        const finalGroup = pendingGroup || 'Sem grupo';
        const finalName = pendingName || url.split('?')[0].split('/').pop() || 'Canal sem nome';
        const finalUa = ua || pendingUa;
        const finalRef = ref || pendingRef;
        const block = [
          pendingExtinf || formatExtinfLine(finalName, pendingLogo, finalGroup, pendingTvgId),
          ...pendingHeaders,
          line,
        ].join('\n');

        channels.push({
          name: finalName,
          url,
          logoUrl: pendingLogo,
          groupTitle: finalGroup,
          tvgId: pendingTvgId,
          userAgent: finalUa,
          referrer: finalRef,
          rawExtinf: block,
          securityReport: analyzeUrlSecurity(url),
        });
      } else {
        warnings.push(`Linha ignorada: ${line.slice(0, 60)}`);
      }
      reset();
    }
  }

  if (channels.length === 0) {
    return {
      channels: [],
      warnings,
      errorMessage: 'Nenhum link de canal válido foi encontrado na playlist.',
    };
  }

  return { channels, warnings };
}

function escapeAttr(v: string): string {
  return v.replace(/"/g, "'").replace(/[\r\n]+/g, ' ');
}

export function formatExtinfLine(name: string, logoUrl: string, groupTitle: string, tvgId: string): string {
  const attrs: string[] = [];
  if (tvgId) attrs.push(`tvg-id="${escapeAttr(tvgId)}"`);
  if (logoUrl) attrs.push(`tvg-logo="${escapeAttr(logoUrl)}"`);
  if (groupTitle) attrs.push(`group-title="${escapeAttr(groupTitle)}"`);
  const joined = attrs.length ? ' ' + attrs.join(' ') : '';
  return `#EXTINF:-1${joined},${name}`;
}

export function formatExtinfBlock(item: {
  name: string;
  logoUrl: string;
  groupTitle: string;
  tvgId: string;
  userAgent: string;
  referrer: string;
  url: string;
}): string {
  const lines = [formatExtinfLine(item.name, item.logoUrl, item.groupTitle, item.tvgId)];
  if (item.userAgent) lines.push(`#EXTVLCOPT:http-user-agent=${item.userAgent}`);
  if (item.referrer) lines.push(`#EXTVLCOPT:http-referrer=${item.referrer}`);
  lines.push(item.url);
  return lines.join('\n');
}

export function serializePlaylistToM3u(
  entries: Array<{
    customName: string;
    customLogoUrl: string;
    customGroup: string;
    channel: Channel;
  }>
): string {
  const lines = ['#EXTM3U'];
  for (const e of entries) {
    lines.push(
      formatExtinfBlock({
        name: e.customName,
        logoUrl: e.customLogoUrl,
        groupTitle: e.customGroup,
        tvgId: e.channel.tvgId,
        userAgent: e.channel.userAgent,
        referrer: e.channel.referrer,
        url: e.channel.url,
      })
    );
  }
  return lines.join('\n') + '\n';
}
