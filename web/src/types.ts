export type ChannelStatus = 'UNCHECKED' | 'ONLINE' | 'OFFLINE' | 'UNVERIFIABLE';
export type CurationStatus = 'PENDING' | 'ADDED' | 'NOT_WORKING';
export type SecurityLevel = 'SAFE' | 'WARNING' | 'DANGEROUS';
export type VodMediaType = 'MOVIE' | 'SERIES' | 'OTHER';
export type VodLinkKind = 'DIRECT_STREAM' | 'EXTERNAL_LINK';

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
  curationStatus?: CurationStatus;
  latencyMs?: number;
  securityLevel: SecurityLevel;
  securitySummary: string;
  isFavorite: boolean;
  normKey?: string;
  resolution?: string;
  bandwidth?: number;
  bestUrl?: string;
  score?: number;
}

export interface VodSource {
  id: string;
  name: string;
  sourceUrl?: string;
  detectedFormat: string;
  lastUpdatedAt: number;
  lastError?: string;
  itemCount: number;
}

export interface VodItem {
  id: string;
  sourceId: string;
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
  securityLevel: SecurityLevel;
  securitySummary: string;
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
  divisions?: string[];
  epgUrl?: string;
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

export type AppTab = 'import' | 'channels' | 'vod' | 'playlists';
