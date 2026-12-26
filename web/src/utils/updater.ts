export interface DesktopUpdateInfo {
  tagName: string;
  version: string;
  title: string;
  notes: string;
  publishedAt: string;
  downloadUrl: string;
  assetName: string;
  assetSize: number;
  assetKind: 'setup' | 'portable';
  htmlUrl: string;
}

const DEFAULT_REPO = 'davicampos1008/-Minha-TV';
const STORAGE_REPO_KEY = 'minhatv_github_repo';
const REPO_SEGMENT_REGEX = /^[A-Za-z0-9_.-]+$/;
const ALLOWED_GITHUB_HOSTS = new Set([
  'github.com',
  'api.github.com',
  'objects.githubusercontent.com',
  'release-assets.githubusercontent.com',
  'codeload.github.com',
]);

export function getDefaultGithubRepo(): string {
  const saved = typeof localStorage !== 'undefined' ? localStorage.getItem(STORAGE_REPO_KEY) : null;
  if (saved && normalizeRepoSlug(saved)) return normalizeRepoSlug(saved)!;
  const fromEnv = import.meta.env.VITE_GITHUB_REPO || '';
  return normalizeRepoSlug(fromEnv) || DEFAULT_REPO;
}

export function saveGithubRepo(raw: string): string | null {
  const clean = normalizeRepoSlug(raw);
  if (!clean) return null;
  if (typeof localStorage !== 'undefined') {
    localStorage.setItem(STORAGE_REPO_KEY, clean);
  }
  return clean;
}

export function getDefaultAppVersion(): string {
  const fromEnv = (import.meta.env.VITE_APP_VERSION || '').trim();
  return fromEnv || '1.0.0';
}

export function normalizeRepoSlug(raw: string): string | null {
  const trimmed = raw.trim().replace(/\/+$/, '');
  if (!trimmed) return null;
  let candidate = trimmed;
  if (candidate.toLowerCase().startsWith('https://github.com/')) {
    candidate = candidate.slice('https://github.com/'.length);
  } else if (candidate.toLowerCase().startsWith('http://github.com/')) {
    candidate = candidate.slice('http://github.com/'.length);
  }
  const parts = candidate.replace(/\.git$/i, '').split('/');
  if (parts.length !== 2) return null;
  const [owner, repo] = parts;
  if (owner === '.' || owner === '..' || repo === '.' || repo === '..' || owner.includes('..') || repo.includes('..')) {
    return null;
  }
  if (!REPO_SEGMENT_REGEX.test(owner) || !REPO_SEGMENT_REGEX.test(repo)) return null;
  return `${owner}/${repo}`;
}

export function isAllowedGitHubUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl);
    return parsed.protocol === 'https:' && ALLOWED_GITHUB_HOSTS.has(parsed.hostname.toLowerCase());
  } catch {
    return false;
  }
}

export function extractSemver(tagName: string, title = ''): string {
  const m1 = tagName.match(/(\d+(?:\.\d+){1,3})/);
  if (m1) return m1[1];
  const m2 = title.match(/(\d+(?:\.\d+){1,3})/);
  if (m2) return m2[1];
  return tagName.replace(/^windows-v/i, '').replace(/^v/i, '') || '1.0.0';
}

export function compareSemver(a: string, b: string): number {
  const pa = a.split('.').map((n) => parseInt(n, 10) || 0);
  const pb = b.split('.').map((n) => parseInt(n, 10) || 0);
  const len = Math.max(pa.length, pb.length);
  for (let i = 0; i < len; i++) {
    const va = pa[i] || 0;
    const vb = pb[i] || 0;
    if (va !== vb) return va > vb ? 1 : -1;
  }
  return 0;
}

interface GitHubAsset {
  name?: string;
  size?: number;
  browser_download_url?: string;
}

interface GitHubRelease {
  draft?: boolean;
  prerelease?: boolean;
  tag_name?: string;
  name?: string;
  body?: string;
  published_at?: string;
  html_url?: string;
  assets?: GitHubAsset[];
}

function pickWindowsAsset(assets: GitHubAsset[], preferPortable: boolean): { asset: GitHubAsset; kind: 'setup' | 'portable' } | null {
  const exes = assets.filter(
    (a) => typeof a.name === 'string' && a.name.toLowerCase().endsWith('.exe') && typeof a.browser_download_url === 'string' && isAllowedGitHubUrl(a.browser_download_url)
  );
  if (exes.length === 0) return null;

  const portable = exes.find((a) => a.name!.toLowerCase().includes('portable'));
  const setup = exes.find((a) => a.name!.toLowerCase().includes('setup'));

  if (preferPortable) {
    if (portable) return { asset: portable, kind: 'portable' };
    if (setup) return { asset: setup, kind: 'setup' };
    return { asset: exes[0], kind: 'portable' };
  }
  if (setup) return { asset: setup, kind: 'setup' };
  if (portable) return { asset: portable, kind: 'portable' };
  return { asset: exes[0], kind: 'setup' };
}

export async function checkForWindowsUpdate(
  repoInput: string,
  currentVersion: string,
  preferPortable: boolean
): Promise<DesktopUpdateInfo | null> {
  const repo = normalizeRepoSlug(repoInput);
  if (!repo) {
    throw new Error('Repositório GitHub inválido. Use o formato usuario/repositorio.');
  }

  const res = await fetch(`https://api.github.com/repos/${repo}/releases?per_page=15`, {
    headers: { Accept: 'application/vnd.github+json' },
  });
  if (res.status === 404) {
    throw new Error(`Repositório "${repo}" não encontrado ou sem releases públicas.`);
  }
  if (res.status === 403) {
    throw new Error('Limite da API do GitHub atingido. Tente novamente em alguns minutos.');
  }
  if (!res.ok) {
    throw new Error(`Falha ao verificar atualizações (HTTP ${res.status}).`);
  }

  const releases = (await res.json()) as GitHubRelease[];
  if (!Array.isArray(releases)) return null;

  let best: DesktopUpdateInfo | null = null;
  for (const rel of releases) {
    if (rel.draft || rel.prerelease || !Array.isArray(rel.assets)) continue;
    const picked = pickWindowsAsset(rel.assets, preferPortable);
    if (!picked) continue;

    const tagName = (rel.tag_name || '').trim();
    const title = (rel.name || tagName).trim();
    const version = extractSemver(tagName, title);
    const candidate: DesktopUpdateInfo = {
      tagName,
      version,
      title,
      notes: (rel.body || '').trim(),
      publishedAt: rel.published_at || '',
      downloadUrl: picked.asset.browser_download_url!,
      assetName: picked.asset.name || 'MinhaTV-Windows-Setup.exe',
      assetSize: picked.asset.size || 0,
      assetKind: picked.kind,
      htmlUrl: rel.html_url || '',
    };

    if (!best || compareSemver(candidate.version, best.version) > 0) {
      best = candidate;
    }
  }

  if (!best) return null;
  return compareSemver(best.version, currentVersion) > 0 ? best : null;
}

export function formatBytesMb(bytes: number): string {
  if (!bytes || bytes <= 0) return '0 MB';
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}
