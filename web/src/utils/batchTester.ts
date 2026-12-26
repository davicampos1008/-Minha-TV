import { Channel, ChannelStatus } from '../types';
import { analyzeUrlSecurity } from './security';

export interface ProbeResult {
  status: ChannelStatus;
  reason: string;
  latencyMs?: number;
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
      return { status: 'ONLINE', reason: `HTTP ${resp.status}`, latencyMs };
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
    // Browsers throw TypeError on CORS rejection; avoid falsely marking CORS-blocked channels offline in browser!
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
