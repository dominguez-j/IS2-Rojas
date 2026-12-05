export type BlockedUser = {
  username: string;
  createdAt: string;
};

export interface BlockRepository {
  list(): Promise<BlockedUser[]>;
  block(username: string): Promise<void>;
  unblock(username: string): Promise<void>;
}
