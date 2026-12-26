import { Channel, CustomPlaylist, PlaylistSource, VodItem, VodSource } from '../types';

const DB_NAME = 'minha_tv_indexeddb';
const DB_VERSION = 1;
const STORE_KV = 'kv';

export interface AppStorageSnapshot {
  sources: PlaylistSource[];
  channels: Channel[];
  playlists: CustomPlaylist[];
  vodSources?: VodSource[];
  vodItems?: VodItem[];
}

function openDb(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_KV)) {
        db.createObjectStore(STORE_KV);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function loadSnapshot(): Promise<AppStorageSnapshot> {
  try {
    const db = await openDb();
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(STORE_KV, 'readonly');
      const store = tx.objectStore(STORE_KV);
      const req = store.get('snapshot');
      req.onsuccess = () => {
        const val = req.result as AppStorageSnapshot | undefined;
        resolve({
          sources: val?.sources || [],
          channels: val?.channels || [],
          playlists: val?.playlists || [],
          vodSources: val?.vodSources || [],
          vodItems: val?.vodItems || [],
        });
      };
      req.onerror = () => reject(req.error);
    });
  } catch {
    return { sources: [], channels: [], playlists: [], vodSources: [], vodItems: [] };
  }
}

export async function saveSnapshot(snapshot: AppStorageSnapshot): Promise<void> {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_KV, 'readwrite');
    const store = tx.objectStore(STORE_KV);
    store.put(snapshot, 'snapshot');
    tx.oncomplete = () => resolve();
    tx.onerror = () => reject(tx.error);
  });
}
