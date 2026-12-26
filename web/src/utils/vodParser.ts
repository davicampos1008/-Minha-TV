import { SecurityReport, VodItem, VodLinkKind, VodMediaType } from '../types';
import { formatExtinfBlock, parseM3u } from './m3u';
import { analyzeUrlSecurity } from './security';

export interface ParsedVodItem {
  title: string;
  rawTitle: string;
  url: string;
  posterUrl: string;
  category: string;
  synopsis: string;
  mediaType: VodMediaType;
  linkKind: VodLinkKind;
  year: string;
  quality: string;
  seasonEpisode: string;
  fileSize: string;
  userAgent: string;
  referrer: string;
  securityReport: SecurityReport;
}

export interface VodParseResult {
  items: ParsedVodItem[];
  detectedFormat: string;
  warnings: string[];
  errorMessage?: string;
}

const VIDEO_EXTENSIONS = new Set([
  'mp4', 'mkv', 'avi', 'mov', 'webm', 'm3u8', 'mpd', 'ts', 'flv', 'm4v', 'mpg', 'mpeg', 'wmv',
]);
const IGNORED_ASSET_EXTENSIONS = new Set([
  'css', 'js', 'png', 'jpg', 'jpeg', 'gif', 'webp', 'svg', 'ico', 'woff', 'woff2', 'ttf', 'map',
]);
const YEAR_REGEX = /\b(19\d{2}|20[0-3]\d)\b/;
const SEASON_EPISODE_REGEX = /\b[Ss](\d{1,2})[Ee](\d{1,3})\b|\b(\d{1,2})x(\d{1,2})\b/;
const SEASON_ONLY_REGEX = /\b(?:S|Season|Temporada)\s*(\d{1,2})\b/i;
const QUALITY_REGEX =
  /\b(2160p|4K|UHD|1080p|720p|480p|WEB-DL|WEBRip|BluRay|BDRip|HDRip|HDTV|REMUX|x265|HEVC|x264|H\.?264|H\.?265|DUAL|DUBLADO|LEGENDADO)\b/gi;
const SIZE_REGEX = /\b(\d+(?:[.,]\d+)?\s*(?:GB|MB|TB|GiB|MiB))\b/i;

function extractExtension(url: string): string {
  const path = url.split('?')[0].split('#')[0];
  const last = path.split('/').pop() || '';
  const dot = last.lastIndexOf('.');
  return dot >= 0 ? last.slice(dot + 1).toLowerCase() : '';
}

function resolveUrl(raw: string, baseUrl?: string): string {
  const trimmed = raw.trim();
  if (!trimmed) return '';
  if (trimmed.includes('://') || /^magnet:/i.test(trimmed)) return trimmed;
  if (!baseUrl) return trimmed;
  try {
    return new URL(trimmed, baseUrl).toString();
  } catch {
    return trimmed;
  }
}

function inferNameFromUrl(url: string): string {
  if (/^magnet:/i.test(url)) {
    const match = /[?&]dn=([^&]+)/.exec(url);
    if (match?.[1]) {
      try {
        return decodeURIComponent(match[1].replace(/\+/g, ' '));
      } catch {
        return match[1];
      }
    }
    return 'Link Magnet';
  }
  const clean = url.split('?')[0].split('#')[0];
  return clean.split('/').pop()?.trim() || 'Título VOD';
}

function formatBytes(bytes: number): string {
  const gb = bytes / (1024 * 1024 * 1024);
  if (gb >= 1) return `${gb.toFixed(2)} GB`;
  const mb = bytes / (1024 * 1024);
  return `${Math.round(mb)} MB`;
}

export function analyzeVodUrlSecurity(rawUrl: string): SecurityReport {
  const trimmed = rawUrl.trim();
  if (/^magnet:/i.test(trimmed)) {
    return {
      level: 'WARNING',
      score: 72,
      reasons: ['Link magnet não reproduz diretamente no player — requer cliente externo compatível.'],
      summary: 'Link externo (magnet)',
    };
  }
  return analyzeUrlSecurity(trimmed);
}

export function classifyVodLinkKind(url: string): VodLinkKind {
  const lower = url.trim().toLowerCase();
  if (lower.startsWith('magnet:')) return 'EXTERNAL_LINK';
  const ext = extractExtension(lower);
  if (
    VIDEO_EXTENSIONS.has(ext) ||
    lower.includes('.m3u8') ||
    lower.includes('.mpd') ||
    lower.includes('/movie/') ||
    lower.includes('/series/')
  ) {
    return 'DIRECT_STREAM';
  }
  return 'EXTERNAL_LINK';
}

export function isM3uChannelVod(name: string, groupTitle: string, url: string): boolean {
  const ext = extractExtension(url);
  if (['mp4', 'mkv', 'avi', 'mov', 'webm', 'm4v', 'mpg', 'mpeg', 'wmv'].includes(ext)) return true;
  const u = url.toLowerCase();
  if (u.includes('/movie/') || u.includes('/series/') || u.includes('/vod/')) return true;
  const g = groupTitle.toLowerCase();
  if (
    g.includes('filme') ||
    g.includes('movie') ||
    g.includes('série') ||
    g.includes('serie') ||
    g.includes('vod') ||
    g.includes('lançamento') ||
    g.includes('lancamento') ||
    g.includes('anime') ||
    g.includes('novela')
  ) {
    return true;
  }
  return SEASON_EPISODE_REGEX.test(name);
}

export function extractVodMetadata(
  rawTitle: string,
  groupOrCategory: string,
  url: string
): {
  cleanTitle: string;
  mediaType: VodMediaType;
  year: string;
  quality: string;
  seasonEpisode: string;
} {
  const combined = `${rawTitle} ${groupOrCategory} ${url}`;
  const seMatch = SEASON_EPISODE_REGEX.exec(rawTitle) || SEASON_EPISODE_REGEX.exec(url);
  let seasonEpisode = '';
  if (seMatch?.[1]) {
    seasonEpisode = `S${seMatch[1].padStart(2, '0')}E${seMatch[2].padStart(2, '0')}`;
  } else if (seMatch?.[3]) {
    seasonEpisode = `S${seMatch[3].padStart(2, '0')}E${seMatch[4].padStart(2, '0')}`;
  } else {
    const sOnly = SEASON_ONLY_REGEX.exec(rawTitle);
    if (sOnly?.[1]) seasonEpisode = `T${sOnly[1].padStart(2, '0')}`;
  }

  const qualitiesSet = new Set<string>();
  QUALITY_REGEX.lastIndex = 0;
  let qm: RegExpExecArray | null;
  while ((qm = QUALITY_REGEX.exec(combined)) !== null && qualitiesSet.size < 3) {
    qualitiesSet.add(qm[1].toUpperCase());
  }
  const quality = Array.from(qualitiesSet).join(' • ');

  const year = YEAR_REGEX.exec(rawTitle)?.[1] || '';

  const catLower = groupOrCategory.toLowerCase();
  const urlLower = url.toLowerCase();
  let mediaType: VodMediaType = 'OTHER';
  if (
    seasonEpisode ||
    catLower.includes('série') ||
    catLower.includes('serie') ||
    catLower.includes('tv') ||
    catLower.includes('episod') ||
    catLower.includes('anime') ||
    catLower.includes('novela') ||
    urlLower.includes('/series/')
  ) {
    mediaType = 'SERIES';
  } else if (
    catLower.includes('filme') ||
    catLower.includes('movie') ||
    catLower.includes('cinema') ||
    catLower.includes('lançamento') ||
    urlLower.includes('/movie/') ||
    year ||
    quality ||
    ['mp4', 'mkv', 'avi', 'mov', 'webm'].includes(extractExtension(url))
  ) {
    mediaType = 'MOVIE';
  }

  const cleanTitle =
    rawTitle
      .replace(/[._]+/g, ' ')
      .replace(/\s+/g, ' ')
      .trim() || inferNameFromUrl(url);

  return { cleanTitle, mediaType, year, quality, seasonEpisode };
}

function parseRssOrAtom(xml: string, baseUrl?: string): VodParseResult {
  try {
    const doc = new DOMParser().parseFromString(xml, 'text/xml');
    const nodes = Array.from(doc.querySelectorAll('item, entry'));
    const items: ParsedVodItem[] = [];

    for (const node of nodes) {
      const title = node.querySelector('title')?.textContent?.trim() || '';
      const enclosure = node.querySelector('enclosure') || node.getElementsByTagName('media:content')[0];
      const enclosureUrl = enclosure?.getAttribute('url') || '';
      const lengthAttr = Number(enclosure?.getAttribute('length') || 0);
      const linkEl = node.querySelector('link');
      const linkUrl = linkEl?.getAttribute('href') || linkEl?.textContent?.trim() || '';
      const chosenUrl = resolveUrl(enclosureUrl || linkUrl, baseUrl);
      if (!chosenUrl || !title) continue;

      const rawDesc =
        node.querySelector('description, summary, content')?.textContent ||
        node.getElementsByTagName('content:encoded')[0]?.textContent ||
        '';
      const cleanDesc = rawDesc.replace(/<[^>]+>/g, ' ').replace(/\s+/g, ' ').trim();
      const thumbEl =
        node.getElementsByTagName('media:thumbnail')[0] ||
        node.getElementsByTagName('itunes:image')[0];
      let poster = thumbEl?.getAttribute('url') || thumbEl?.getAttribute('href') || '';
      if (!poster) {
        const imgMatch = /<img[^>]+src=["']([^"']+)["']/i.exec(rawDesc);
        if (imgMatch?.[1]) poster = imgMatch[1];
      }

      const category = node.querySelector('category')?.textContent?.trim() || '';
      const meta = extractVodMetadata(title, category, chosenUrl);
      const sizeMatch = SIZE_REGEX.exec(`${title} ${cleanDesc}`);
      const fileSize =
        lengthAttr > 0 ? formatBytes(lengthAttr) : sizeMatch?.[1] || '';

      items.push({
        title: meta.cleanTitle,
        rawTitle: title,
        url: chosenUrl,
        posterUrl: resolveUrl(poster, baseUrl),
        category: category || (meta.mediaType === 'SERIES' ? 'Série' : meta.mediaType === 'MOVIE' ? 'Filme' : 'VOD'),
        synopsis: cleanDesc.slice(0, 500),
        mediaType: meta.mediaType,
        linkKind: classifyVodLinkKind(chosenUrl),
        year: meta.year,
        quality: meta.quality,
        seasonEpisode: meta.seasonEpisode,
        fileSize,
        userAgent: '',
        referrer: '',
        securityReport: analyzeVodUrlSecurity(chosenUrl),
      });
    }

    return { items, detectedFormat: 'Feed RSS / Atom', warnings: [] };
  } catch (err) {
    return {
      items: [],
      detectedFormat: 'XML',
      warnings: [],
      errorMessage: `Erro ao ler feed RSS/Atom: ${err instanceof Error ? err.message : 'XML inválido'}`,
    };
  }
}

function parseJsonCatalog(rawJson: string, baseUrl?: string): VodParseResult {
  try {
    const parsed = JSON.parse(rawJson);
    const list: unknown[] | null = Array.isArray(parsed)
      ? parsed
      : ['items', 'streams', 'metas', 'movies', 'series', 'results', 'data', 'vod', 'channels', 'entries']
          .map((k) => parsed?.[k])
          .find((v) => Array.isArray(v)) || null;

    if (!list) {
      return {
        items: [],
        detectedFormat: 'JSON',
        warnings: [],
        errorMessage: 'JSON não contém lista de itens VOD reconhecida.',
      };
    }

    const items: ParsedVodItem[] = [];
    for (const rawObj of list) {
      if (!rawObj || typeof rawObj !== 'object') continue;
      const obj = rawObj as Record<string, unknown>;
      const rawTitle = String(obj.title || obj.name || obj.releaseName || obj.filename || '').trim();
      const rawUrl = String(obj.url || obj.streamUrl || obj.stream_url || obj.videoUrl || obj.link || obj.href || obj.magnet || '').trim();
      if (!rawTitle || !rawUrl) continue;

      const url = resolveUrl(rawUrl, baseUrl);
      const poster = resolveUrl(
        String(obj.poster || obj.posterUrl || obj.cover || obj.image || obj.thumbnail || obj.logo || ''),
        baseUrl
      );
      const category = String(obj.category || obj.genre || obj.group || obj.groupTitle || obj.type || '').trim();
      const synopsis = String(obj.overview || obj.description || obj.synopsis || obj.plot || '').trim().slice(0, 500);
      const fileSize = String(obj.size || obj.fileSize || '').trim();
      const meta = extractVodMetadata(rawTitle, category, url);

      items.push({
        title: meta.cleanTitle,
        rawTitle,
        url,
        posterUrl: poster,
        category: category || (meta.mediaType === 'SERIES' ? 'Série' : meta.mediaType === 'MOVIE' ? 'Filme' : 'VOD'),
        synopsis,
        mediaType: meta.mediaType,
        linkKind: classifyVodLinkKind(url),
        year: String(obj.year || meta.year || ''),
        quality: String(obj.quality || meta.quality || ''),
        seasonEpisode: meta.seasonEpisode,
        fileSize,
        userAgent: String(obj.userAgent || ''),
        referrer: String(obj.referrer || ''),
        securityReport: analyzeVodUrlSecurity(url),
      });
    }

    return { items, detectedFormat: 'Catálogo JSON', warnings: [] };
  } catch {
    return {
      items: [],
      detectedFormat: 'JSON',
      warnings: [],
      errorMessage: 'Conteúdo JSON inválido.',
    };
  }
}

function parseHtmlCatalog(html: string, baseUrl?: string): VodParseResult {
  const lower = html.toLowerCase();
  const hasLoginForm =
    lower.includes('<input') && (lower.includes('type="password"') || lower.includes("type='password'"));
  const hasBotGate =
    lower.includes('cf-browser-verification') ||
    lower.includes('just a moment...') ||
    lower.includes('attention required! | cloudflare');

  const doc = new DOMParser().parseFromString(html, 'text/html');
  const anchors = Array.from(doc.querySelectorAll('a[href]'));
  const seen = new Set<string>();
  const items: ParsedVodItem[] = [];

  for (const a of anchors) {
    const rawHref = (a.getAttribute('href') || '').trim();
    if (
      !rawHref ||
      rawHref.startsWith('#') ||
      rawHref.startsWith('?') ||
      /^(javascript|mailto):/i.test(rawHref)
    ) {
      continue;
    }

    const resolvedUrl = resolveUrl(rawHref, baseUrl);
    if (!resolvedUrl.includes('://') && !/^magnet:/i.test(resolvedUrl)) continue;

    const ext = extractExtension(resolvedUrl);
    if (IGNORED_ASSET_EXTENSIONS.has(ext)) continue;

    const innerText = (a.textContent || '').replace(/\s+/g, ' ').trim();
    if (innerText.toLowerCase() === 'parent directory' || innerText === '../') continue;

    const uLower = resolvedUrl.toLowerCase();
    const isDirect = VIDEO_EXTENSIONS.has(ext) || uLower.includes('.m3u8');
    const isLikelyVod =
      isDirect ||
      uLower.startsWith('magnet:') ||
      ext === 'torrent' ||
      uLower.includes('/movie') ||
      uLower.includes('/film') ||
      uLower.includes('/serie') ||
      uLower.includes('/series') ||
      uLower.includes('/tv/') ||
      uLower.includes('/vod') ||
      uLower.includes('/torrent/') ||
      uLower.includes('/details') ||
      uLower.includes('/watch') ||
      SEASON_EPISODE_REGEX.test(innerText) ||
      YEAR_REGEX.test(innerText);

    if (!isLikelyVod || seen.has(resolvedUrl)) continue;
    const rawName = innerText || inferNameFromUrl(resolvedUrl);
    if (rawName.length < 2) continue;
    if (['login', 'entrar', 'register', 'registrar', 'home', 'contato', 'faq', 'logout', 'sair'].includes(rawName.toLowerCase())) {
      continue;
    }

    seen.add(resolvedUrl);
    const img = a.querySelector('img');
    const posterUrl = img?.getAttribute('src') ? resolveUrl(img.getAttribute('src') || '', baseUrl) : '';
    const meta = extractVodMetadata(rawName, '', resolvedUrl);
    const fileSize = SIZE_REGEX.exec(rawName)?.[1] || '';

    items.push({
      title: meta.cleanTitle,
      rawTitle: rawName,
      url: resolvedUrl,
      posterUrl,
      category: meta.mediaType === 'SERIES' ? 'Série' : meta.mediaType === 'MOVIE' ? 'Filme' : 'VOD',
      synopsis: '',
      mediaType: meta.mediaType,
      linkKind: classifyVodLinkKind(resolvedUrl),
      year: meta.year,
      quality: meta.quality,
      seasonEpisode: meta.seasonEpisode,
      fileSize,
      userAgent: '',
      referrer: '',
      securityReport: analyzeVodUrlSecurity(resolvedUrl),
    });
  }

  if (items.length === 0) {
    const message = hasBotGate
      ? 'O site retornou verificação anti-bot (Cloudflare) e bloqueou a leitura automática. Use um feed RSS/JSON autorizado ou cole o HTML da página.'
      : hasLoginForm
        ? 'Esta página exige login (formulário de senha). Use seu feed RSS/JSON privado ou cole o código HTML da página aberta no navegador.'
        : 'Nenhum link de filme, série ou mídia VOD foi encontrado nesta página HTML.';
    return { items: [], detectedFormat: 'HTML', warnings: [], errorMessage: message };
  }

  return { items, detectedFormat: 'Catálogo / Índice HTML', warnings: [] };
}

export function parseVodRepository(rawContent: string, baseUrl?: string): VodParseResult {
  const cleaned = rawContent.replace(/^\uFEFF/, '').trim();
  if (!cleaned) {
    return { items: [], detectedFormat: 'Vazio', warnings: [], errorMessage: 'O conteúdo da fonte VOD está vazio.' };
  }

  const head = cleaned.slice(0, 1024).toLowerCase();

  if (head.startsWith('#extm3u') || head.includes('#extinf:')) {
    const m3u = parseM3u(cleaned);
    if (!m3u.errorMessage && m3u.channels.length > 0) {
      const items: ParsedVodItem[] = m3u.channels.map((ch) => {
        const meta = extractVodMetadata(ch.name, ch.groupTitle, ch.url);
        return {
          title: meta.cleanTitle,
          rawTitle: ch.name,
          url: ch.url,
          posterUrl: ch.logoUrl,
          category: ch.groupTitle || (meta.mediaType === 'SERIES' ? 'Série' : 'Filme'),
          synopsis: '',
          mediaType: meta.mediaType,
          linkKind: classifyVodLinkKind(ch.url),
          year: meta.year,
          quality: meta.quality,
          seasonEpisode: meta.seasonEpisode,
          fileSize: '',
          userAgent: ch.userAgent,
          referrer: ch.referrer,
          securityReport: ch.securityReport,
        };
      });
      return { items, detectedFormat: 'M3U VOD', warnings: m3u.warnings };
    }
  }

  if (head.startsWith('{') || head.startsWith('[')) {
    const jsonRes = parseJsonCatalog(cleaned, baseUrl);
    if (jsonRes.items.length > 0 || jsonRes.errorMessage) return jsonRes;
  }

  if (head.includes('<rss') || head.includes('<feed') || head.includes('<channel>') || head.startsWith('<?xml')) {
    const xmlRes = parseRssOrAtom(cleaned, baseUrl);
    if (xmlRes.items.length > 0) return xmlRes;
  }

  if (head.includes('<html') || head.includes('<!doctype') || head.includes('<a ')) {
    const htmlRes = parseHtmlCatalog(cleaned, baseUrl);
    if (htmlRes.items.length > 0 || htmlRes.errorMessage) return htmlRes;
  }

  const plainUrls = Array.from(
    new Set(
      cleaned
        .split(/\r?\n/)
        .map((l) => l.trim())
        .filter((l) => /^(https?|magnet):/i.test(l))
    )
  );
  if (plainUrls.length > 0) {
    const items: ParsedVodItem[] = plainUrls.map((url) => {
      const rawTitle = inferNameFromUrl(url);
      const meta = extractVodMetadata(rawTitle, '', url);
      return {
        title: meta.cleanTitle,
        rawTitle,
        url,
        posterUrl: '',
        category: meta.mediaType === 'SERIES' ? 'Série' : meta.mediaType === 'MOVIE' ? 'Filme' : 'VOD',
        synopsis: '',
        mediaType: meta.mediaType,
        linkKind: classifyVodLinkKind(url),
        year: meta.year,
        quality: meta.quality,
        seasonEpisode: meta.seasonEpisode,
        fileSize: '',
        userAgent: '',
        referrer: '',
        securityReport: analyzeVodUrlSecurity(url),
      };
    });
    return { items, detectedFormat: 'Lista de links', warnings: [] };
  }

  return {
    items: [],
    detectedFormat: 'Desconhecido',
    warnings: [],
    errorMessage: 'Não foi possível identificar filmes, séries ou links VOD. Formatos aceitos: RSS/Atom, JSON, M3U ou HTML.',
  };
}

export function serializeVodItemsToM3u(items: VodItem[]): string {
  const lines = ['#EXTM3U'];
  for (const v of items) {
    lines.push(
      formatExtinfBlock({
        name: v.title,
        logoUrl: v.posterUrl,
        groupTitle: v.category || 'VOD',
        tvgId: '',
        userAgent: v.userAgent,
        referrer: v.referrer,
        url: v.url,
      })
    );
  }
  return lines.join('\n') + '\n';
}
