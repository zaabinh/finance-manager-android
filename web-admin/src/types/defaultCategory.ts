export type CategoryType = 'EXPENSE' | 'INCOME'
export type CategoryTypeFilter = 'ALL' | CategoryType

export interface DefaultCategory {
  id: string
  name: string
  categoryType: CategoryType
  iconKey: string
  colorHex: string | null
  sortOrder: number
  createdAt: string
  updatedAt: string
}

export interface DefaultCategoryRequest {
  name: string
  categoryType: CategoryType
  iconKey: string
  colorHex: string | null
}

export interface DefaultCategoryListResponse {
  items: DefaultCategory[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface DefaultCategoryParams {
  page: number
  size: number
  keyword: string
  categoryType?: CategoryTypeFilter
}