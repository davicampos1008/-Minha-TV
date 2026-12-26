export type ChannelStatus = 'UNCHECKED' | 'ONLINE' | 'OFFLINE' | 'UNVERIFIABLE';
export type SecurityLevel = 'SAFE' | 'WARNING' | 'DANGEROUS';

export interface SecurityReport {
  level: SecurityLevel;
  score: number;
  reasons: string[];
  summary: string;
}

export interface PlaylistSource {
  id: string;
  name: string;
  sourceUrl?: string;
  autoUpdate: boolean;
  updateIntervalHours: number;
  lastUpdatedAt: number;
  lastError?: string;
  channelCount: number;
}

export interface Channel {
  id: string;
  sourceId: string;
  name: string;
  url: string;
  logoUrl: string;
  groupTitle: string;
  tvgId: string;
  userAgent: string;
  referrer: string;
  rawExtinf: string;
  status: ChannelStatus;
  statusReason: string;
  latencyMs?: number;
  securityLevel: SecurityLevel;
  securitySummary: string;
  isFavorite: boolean;
}

export interface CustomPlaylistEntry {
  entryId: string;
  channelId: string;
  customName: string;
  customGroup: string;
  customLogoUrl: string;
}

export interface CustomPlaylist {
  id: string;
  name: string;
  entries: CustomPlaylistEntry[];
  updatedAt: number;
}

export interface BatchTestProgress {
  isRunning: boolean;
  isPaused: boolean;
  total: number;
  completed: number;
  onlineCount: number;
  offlineCount: number;
  unverifiableCount: number;
  currentChannelName: string;
}

export type AppTab = 'import' | 'channels' | 'playlists';
