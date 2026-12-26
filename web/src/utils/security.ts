import { SecurityLevel, SecurityReport } from '../types';

const DANGEROUS_SCHEMES = new Set(['javascript', 'data', 'file', 'intent', 'vbscript', 'content']);
const NON_HTTP_SCHEMES = new Set(['rtmp', 'rtmps', 'rtsp', 'udp', 'rtp', 'mms', 'mmsh']);
const DANGEROUS_EXTENSIONS = [
  '.apk', '.aab', '.exe', '.msi', '.bat', '.cmd', '.sh', '.ps1',
  '.vbs', '.scr', '.jar', '.dex', '.so', '.dll', '.dmg', '.pkg',
  '.iso', '.zip', '.rar', '.7z', '.hta', '.pif',
];
const URL_SHORTENERS = new Set([
  'bit.ly', 'tinyurl.com', 't.co', 'is.gd', 'cutt.ly', 'rb.gy', 'shorturl.at', 'ow.ly', 'goo.gl',
]);
const IPV4_REGEX = /^\d{1,3}(\.\d{1,3}){3}$/;

export function analyzeUrlSecurity(rawUrl: string): SecurityReport {
  const trimmed = rawUrl.trim();
  if (!trimmed) {
    return {
      level: 'DANGEROUS',
      score: 0,
      reasons: ['Link vazio ou inválido.'],
      summary: 'Link inválido',
    };
  }

  const reasons: string[] = [];
  let score = 100;
  let forceDangerous = false;
  let forceWarning = false;

  const clean = trimmed.split('|')[0].trim();
  let parsed: URL | null = null;
  try {
    parsed = new URL(clean);
  } catch {
    parsed = null;
  }

  const scheme = (parsed?.protocol?.replace(':', '') || clean.split(':')[0] || '').toLowerCase();

  if (DANGEROUS_SCHEMES.has(scheme)) {
    forceDangerous = true;
    score -= 90;
    reasons.push(`Esquema perigoso (${scheme}:) pode executar scripts ou acessar arquivos locais.`);
  } else if (scheme === 'http') {
    forceWarning = true;
    score -= 18;
    reasons.push('Usa HTTP sem criptografia (em páginas HTTPS do navegador pode ser bloqueado por conteúdo misto).');
  } else if (scheme === 'https') {
    reasons.push('Conexão criptografada HTTPS.');
  } else if (NON_HTTP_SCHEMES.has(scheme)) {
    forceWarning = true;
    score -= 15;
    reasons.push(`Protocolo direto (${scheme}://) não reproduzível no navegador.`);
  } else {
    forceDangerous = true;
    score -= 70;
    reasons.push('Protocolo ausente ou desconhecido.');
  }

  if (parsed && (parsed.username || parsed.password)) {
    forceDangerous = true;
    score -= 60;
    reasons.push('Contém credenciais embutidas (usuário@domínio), técnica comum em links falsos.');
  }

  const host = (parsed?.hostname || '').toLowerCase();
  if (host) {
    if (host.includes('xn--')) {
      forceWarning = true;
      score -= 25;
      reasons.push('Domínio usa Punycode (xn--), possível imitação visual.');
    }
    if (URL_SHORTENERS.has(host)) {
      forceWarning = true;
      score -= 25;
      reasons.push(`Usa encurtador (${host}) que oculta o destino real.`);
    }
    if (IPV4_REGEX.test(host)) {
      forceWarning = true;
      score -= 12;
      reasons.push('Aponta para endereço IP direto em vez de domínio verificado.');
    }
  }

  const pathLower = (parsed?.pathname || clean.split('?')[0]).toLowerCase();
  const matchedDanger = DANGEROUS_EXTENSIONS.find((ext) => pathLower.endsWith(ext));
  if (matchedDanger) {
    forceDangerous = true;
    score -= 85;
    reasons.push(`Aponta para executável ou pacote (${matchedDanger}), não é vídeo nem playlist.`);
  }

  const clamped = Math.max(0, Math.min(100, score));
  const level: SecurityLevel =
    forceDangerous || clamped < 45 ? 'DANGEROUS' : forceWarning || clamped < 85 ? 'WARNING' : 'SAFE';

  const summary =
    level === 'SAFE'
      ? 'Link HTTPS limpo'
      : level === 'WARNING'
        ? reasons.find((r) => !r.startsWith('Conexão')) || 'Requer atenção'
        : reasons[0] || 'Risco detectado';

  return { level, score: clamped, reasons, summary };
}
