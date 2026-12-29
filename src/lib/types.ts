export const HOME_URL = 'minimal://home';
export const MAX_TABS = 10;

export type ActiveView = 'browser' | 'history' | 'bookmarks' | 'vault' | 'downloads';

export interface HistoryEntry {
  url: string;
  title: string;
  lastVisited: number;
  visitCount: number;
  favicon?: string | null;
}

export interface BookmarkEntry {
  url: string;
  title: string;
  createdAt: number;
}

export interface DownloadEntry {
  id: number;
  name: string;
  url: string;
  mime: string;
  size: number;
  timestamp: number;
  status: 'completed' | 'running' | 'failed';
  progress?: number;
  error?: string;
}

export interface VaultCredential {
  host: string;
  username: string;
  password: string;
}

export interface BlocklistEntry {
  url: string;
  hostCount: number;
  byteSize: number;
  lastFetched: number;
  lastAttemptAt: number;
  ok: boolean;
  error: string | null;
  etag: string | null;
  lastModified: string | null;
}

export interface CosmeticEntry {
  url: string;
  ruleCount: number;
  byteSize: number;
  lastFetched: number;
  lastAttemptAt: number;
  ok: boolean;
  error: string | null;
  etag?: string | null;
  lastModified?: string | null;
}

export interface PrefsState {
  homepage: string;
  javaScriptEnabled: boolean;
  customBlocklist: string;
  customFilters: string;
  disabledHosts: string[];
  desktopHosts: string[];
  removeParams: string[];
  freezeIdleForegroundMinutes: number;
  freezeIdleBackgroundMinutes: number;
  vaultNeverSaveHosts: string[];
  blocklistAutoRefreshHours?: number;
}

export interface TabState {
  id: number;
  url: string;
  title: string;
  favicon: string | null;
  historyStack: string[];
  historyIndex: number;
  javaScriptEnabled: boolean;
  frozen: boolean;
  lastUsedAt: number;
  blockedCount: number;
  blockedItems: string[];
  loading: boolean;
  progress: number;
  srcDoc: string | null;
  error: string | null;
  hasPasswordForm: boolean;
  passwordFormOrigin: string | null;
}

export interface PendingCredentialSave {
  host: string;
  username: string;
  password: string;
}

export interface ToastMessage {
  id: number;
  text: string;
  tone?: 'default' | 'accent' | 'danger' | 'success';
}
