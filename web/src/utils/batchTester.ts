import { Channel, ChannelStatus } from '../types';
import { computeChannelScore, formatResolutionBadge } from './m3u';
import { analyzeUrlSecurity } from './security';

export interface ProbeResult {
  status: ChannelStatus;
  reason: string;
  latencyMs?: number;
  resolution?: string;
  bandwidth?: number;
  bestUrl?: string;
  score?: number;
}

const OK_CONTENT_TYPES = ['mpegurl', 'mp2t', 'octet-stream', 'video/', 'dash+xml'];

async function readUpTo4Kb(resp: Response): Promise<Uint8Array> {
  if (!resp.body) return new Uint8Array(0);
  const reader = resp.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (total < 4096) {
      const { done, value } = await reader.read();
      if (done || !value) break;
      const needed = Math.min(value.length, 4096 - total);
      chunks.push(value.subarray(0, needed));
      total += needed;
    }
  } finally {
    await reader.cancel().catch(() => {});
  }
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) {
    merged.set(c, offset);
    offset += c.length;
  }
  return merged;
}

function extractBestHlsVariant(text: string, baseUrl: string): {
  url: string;
  bandwidth?: number;
  resolution?: string;
} | null {
  const lines = text.split(/\r?\n/).map((l) => l.trim());
  let best: { url: string; bandwidth: number; pixels: number; resolution?: string } | null = null;

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    if (!line.toUpperCase().startsWith('#EXT-X-STREAM-INF')) continue;
    const bwMatch = line.match(/BANDWIDTH=(\d+)/i);
    const resMatch = line.match(/RESOLUTION=(\d+)x(\d+)/i);
    const bandwidth = bwMatch ? Number(bwMatch[1]) : 0;
    const w = resMatch ? Number(resMatch[1]) : 0;
    const h = resMatch ? Number(resMatch[2]) : 0;
    const resolution = w > 0 && h > 0 ? `${w}x${h}` : undefined;
    const pixels = w * h;

    let nextUrl = '';
    for (let j = i + 1; j < lines.length; j++) {
      const cand = lines[j];
      if (cand && !cand.startsWith('#')) {
        try {
          nextUrl = new URL(cand, baseUrl).toString();
        } catch {
          nextUrl = cand;
        }
        break;
      }
    }
    if (!nextUrl) continue;
    if (!best || bandwidth > best.bandwidth || (bandwidth === best.bandwidth && pixels > best.pixels)) {
      best = { url: nextUrl, bandwidth, pixels, resolution };
    }
  }

  return best
    ? {
        url: best.url,
        bandwidth: best.bandwidth > 0 ? best.bandwidth : undefined,
        resolution: best.resolution,
      }
    : null;
}

export async function probeChannelStream(channel: Channel, timeoutSeconds: number): Promise<ProbeResult> {
  const sec = analyzeUrlSecurity(channel.url);
  if (sec.level === 'DANGEROUS') {
    return { status: 'UNVERIFIABLE', reason: `Bloqueado por segurança: ${sec.summary}` };
  }

  const lower = channel.url.toLowerCase();
  if (!lower.startsWith('http://') && !lower.startsWith('https://')) {
    return {
      status: 'UNVERIFIABLE',
      reason: 'Protocolo não-HTTP não verificável no navegador.',
    };
  }

  if (typeof window !== 'undefined' && window.location.protocol === 'https:' && lower.startsWith('http://')) {
    return {
      status: 'UNVERIFIABLE',
      reason: 'Link http:// em página https:// (bloqueado por conteúdo misto no navegador; não marcado como offline).',
    };
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutSeconds * 1000);
  const start = performance.now();

  try {
    const headers: Record<string, string> = {};
    if (channel.userAgent) headers['X-MinhaTV-UA'] = channel.userAgent;
    if (channel.referrer) headers['X-MinhaTV-Referer'] = channel.referrer;

    const resp = await fetch(channel.url, {
      method: 'GET',
      signal: controller.signal,
      headers: Object.keys(headers).length ? headers : undefined,
    });
    const latencyMs = Math.max(1, Math.round(performance.now() - start));

    if (resp.ok) {
      const ctype = (resp.headers.get('content-type') || '').toLowerCase();
      if (ctype.includes('application/vnd.android.package-archive') || ctype.includes('x-msdownload')) {
        return { status: 'UNVERIFIABLE', reason: 'Servidor retornou arquivo executável/APK.', latencyMs };
      }

      const bytes = await readUpTo4Kb(resp);
      const preview = new TextDecoder('utf-8', { fatal: false }).decode(bytes);
      const trimmed = preview.trimStart();
      const hasExtM3u = /^#EXTM3U/i.test(trimmed) || preview.toUpperCase().includes('#EXT-X-');
      const isHtml =
        (ctype.includes('text/html') || /^<!doctype html|^<html/i.test(trimmed)) && !hasExtM3u;

      if (isHtml) {
        return {
          status: 'UNVERIFIABLE',
          reason: `Retornou HTML em vez de fluxo de mídia (HTTP ${resp.status}).`,
          latencyMs,
        };
      }

      const isMpegTs = bytes.length >= 4 && bytes[0] === 0x47 && (bytes.length < 189 || bytes[188] === 0x47);
      const hasVideoMime = OK_CONTENT_TYPES.some((k) => ctype.includes(k));

      let resolution: string | undefined;
      let bandwidth: number | undefined;
      let bestUrl: string | undefined;

      if (hasExtM3u && preview.toUpperCase().includes('#EXT-X-STREAM-INF')) {
        const variant = extractBestHlsVariant(preview, resp.url || channel.url);
        if (variant) {
          resolution = variant.resolution;
          bandwidth = variant.bandwidth;
          bestUrl = variant.url;
        }
      }

      if (!hasExtM3u && !isMpegTs && !hasVideoMime) {
        return {
          status: 'UNVERIFIABLE',
          reason: `HTTP ${resp.status} mas resposta não parece stream HLS/TS (${ctype || 'desconhecido'}).`,
          latencyMs,
        };
      }

      const score = computeChannelScore(latencyMs, resolution, bandwidth);
      const resLabel = formatResolutionBadge(resolution) || (hasExtM3u ? 'HLS' : isMpegTs ? 'MPEG-TS' : 'Stream');
      return {
        status: 'ONLINE',
        reason: `HTTP ${resp.status} • ${resLabel} • Score ${Math.round(score)}`,
        latencyMs,
        resolution,
        bandwidth,
        bestUrl,
        score,
      };
    }

    if (resp.status === 401 || resp.status === 403 || resp.status === 429) {
      return {
        status: 'UNVERIFIABLE',
        reason: `HTTP ${resp.status} (exige cabeçalho ou token; não marcado como offline).`,
        latencyMs,
      };
    }

    return {
      status: 'OFFLINE',
      reason: `HTTP ${resp.status}`,
      latencyMs,
    };
  } catch (err: unknown) {
    const latencyMs = Math.max(1, Math.round(performance.now() - start));
    if (err instanceof DOMException && err.name === 'AbortError') {
      return { status: 'OFFLINE', reason: 'Tempo limite esgotado.', latencyMs };
    }
    if (typeof window !== 'undefined' && window.location.protocol.startsWith('http') && err instanceof TypeError) {
      return {
        status: 'UNVERIFIABLE',
        reason: 'Bloqueio de CORS ou erro de rede no navegador (teste no app Android/Windows).',
        latencyMs,
      };
    }
    return {
      status: 'OFFLINE',
      reason: 'Falha de conexão com o servidor.',
      latencyMs,
    };
  } finally {
    clearTimeout(timer);
  }
}
