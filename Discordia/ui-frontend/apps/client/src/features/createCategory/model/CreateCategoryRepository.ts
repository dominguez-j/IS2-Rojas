export interface CreateCategoryRepository {
  createCategory(serverId: string, name: string): Promise<void>;
}
