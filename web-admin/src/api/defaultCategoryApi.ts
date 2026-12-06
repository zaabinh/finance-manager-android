
import axiosClient from './axiosClient'
import { API_ENDPOINTS } from '../config/api'
import type { ApiResponse } from '../types/api'
import type {
  DefaultCategory,
  DefaultCategoryRequest,
  DefaultCategoryListResponse,
  DefaultCategoryParams,
} from '../types/defaultCategory'

const ENDPOINT = API_ENDPOINTS.ADMIN.DEFAULT_CATEGORIES

export const defaultCategoryApi = {
  async getCategories(params: DefaultCategoryParams): Promise<DefaultCategoryListResponse> {
    const response = await axiosClient.get<ApiResponse<DefaultCategoryListResponse>>(ENDPOINT, { params })
    return response.data.data
  },

  async createCategory(data: DefaultCategoryRequest): Promise<DefaultCategory> {
    const response = await axiosClient.post<ApiResponse<DefaultCategory>>(ENDPOINT, data)
    return response.data.data
  },

  async updateCategory(id: string, data: DefaultCategoryRequest): Promise<DefaultCategory> {
    const response = await axiosClient.put<ApiResponse<DefaultCategory>>(`${ENDPOINT}/${id}`, data)
    return response.data.data
  },

  async deleteCategory(id: string): Promise<void> {
    await axiosClient.delete(`${ENDPOINT}/${id}`)
  },
}
