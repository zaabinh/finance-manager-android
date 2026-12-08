
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { defaultCategoryApi } from '../api/defaultCategoryApi'
import { useAuth } from './useAuth'
import type { DefaultCategoryParams, DefaultCategoryRequest } from '../types/defaultCategory'

export function useDefaultCategories(params: DefaultCategoryParams) {
  const { user, isAuthenticated } = useAuth()

  return useQuery({
    queryKey: ['admin', 'default-categories', user?.id, params],
    queryFn: () => defaultCategoryApi.getCategories(params),
    enabled: isAuthenticated && user?.role === 'ADMIN',
    staleTime: 30 * 1000,
    gcTime: 5 * 60 * 1000,
    retry: false,
    refetchOnWindowFocus: true,
  })
}

export function useDefaultCategoryMutations() {
  const queryClient = useQueryClient()
  const { user } = useAuth()

  const invalidateCategories = () =>
    queryClient.invalidateQueries({
      queryKey: ['admin', 'default-categories', user?.id],
    })

  const createCategory = useMutation({
    mutationFn: (data: DefaultCategoryRequest) => defaultCategoryApi.createCategory(data),
    onSuccess: invalidateCategories,
    retry: false,
  })

  const updateCategory = useMutation({
    mutationFn: ({ id, data }: { id: string; data: DefaultCategoryRequest }) =>
      defaultCategoryApi.updateCategory(id, data),
    onSuccess: invalidateCategories,
    retry: false,
  })

  const deleteCategory = useMutation({
    mutationFn: (id: string) => defaultCategoryApi.deleteCategory(id),
    onSuccess: invalidateCategories,
    retry: false,
  })

  return { createCategory, updateCategory, deleteCategory }
}
