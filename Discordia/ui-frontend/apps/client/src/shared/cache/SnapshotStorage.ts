/** Persistencia de snapshots validados por el repositorio que los consume. */
export interface SnapshotStorage {
  list?(): Promise<unknown[]>;
  get(key: string): Promise<unknown>;
  put(key: string, snapshot: unknown): Promise<void>;
  remove(key: string): Promise<void>;
}
