import CategoryDeleteModal from '../../components/categories/CategoryDeleteModal'
import CategoryFormModal from '../../components/categories/CategoryFormModal'
import { useEffect, useState } from 'react'
import { Search, Plus, RefreshCw, LoaderCircle, AlertCircle } from 'lucide-react'
import Button from '../../components/ui/Button'
import Card from '../../components/ui/Card'
import Input from '../../components/ui/Input'
import Pagination from '../../components/ui/Pagination'
import CategoryTable from '../../components/categories/CategoryTable'
import { useDefaultCategories, useDefaultCategoryMutations } from '../../hooks/useDefaultCategories'
import { getApiErrorMessage } from '../../utils/apiError'
import type {
  DefaultCategoryParams, DefaultCategory, DefaultCategoryRequest, CategoryTypeFilter,
} from '../../types/defaultCategory'

const PAGE_SIZE = 6
const SEARCH_DELAY = 400

export default function DefaultCategoryPage() {
    const [formState, setFormState] = useState<{ category: DefaultCategory | null } | null>(null)
    const [deleteTarget, setDeleteTarget] = useState<DefaultCategory | null>(null)
    const { createCategory, updateCategory, deleteCategory } = useDefaultCategoryMutations()
  const [keyword, setKeyword] = useState('')
  const [params, setParams] = useState<DefaultCategoryParams>({
    page: 0, size: PAGE_SIZE, keyword: '', categoryType: 'ALL',
  })

  useEffect(() => {
    const timeoutId = window.setTimeout(() => {
      const search = keyword.trim()
      setParams((previous) => previous.keyword === search
        ? previous : { ...previous, keyword: search, page: 0 })
    }, SEARCH_DELAY)

    return () => window.clearTimeout(timeoutId)
  }, [keyword])

  const { data, error, isPending, isError, isFetching, refetch } =
    useDefaultCategories(params)

  const firstItem = data?.items.length ? data.page * data.size + 1 : 0
  const lastItem = data?.items.length ? data.page * data.size + data.items.length : 0

  async function handleSaveCategory(data: DefaultCategoryRequest) {
  if (formState?.category) {
    await updateCategory.mutateAsync({ id: formState.category.id, data })
    if ((params.categoryType ?? 'ALL') !== 'ALL' &&
    params.categoryType !== data.categoryType) {
  setParams((previous) => ({ ...previous, page: 0 }))
}
  } else {
    await createCategory.mutateAsync(data)
  }

  setFormState(null)
}

async function handleDeleteCategory() {
  if (!deleteTarget) return

  const shouldGoBack = data?.items.length === 1 && params.page > 0
  await deleteCategory.mutateAsync(deleteTarget.id)

  if (shouldGoBack) {
    setParams((previous) => ({ ...previous, page: Math.max(0, previous.page - 1) }))
  }
  setDeleteTarget(null)
}

  function handleResetFilters() {
    setKeyword('')
    setParams({ page: 0, size: PAGE_SIZE, keyword: '', categoryType: 'ALL' })
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-ink">Danh mục mặc định</h1>
          <p className="mt-2 text-sm text-ink-secondary">
            Quản lý danh mục mặc định của hệ thống
          </p>
        </div>
        <Button variant="secondary" disabled={isFetching} onClick={() => void refetch()}>
          <RefreshCw size={17} className={isFetching ? 'animate-spin' : ''} />
          Làm mới
        </Button>
      </div>

      <Card className="space-y-5 p-5">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
          <div className="min-w-0 flex-1">
            <Input
              type="search"
              value={keyword}
              placeholder="Tìm kiếm danh mục..."
              aria-label="Tìm kiếm danh mục"
              maxLength={200}
              leftIcon={<Search size={19} />}
              onChange={(event) => setKeyword(event.target.value)}
            />
          </div>
          <select
  aria-label="Lọc loại danh mục"
  value={params.categoryType ?? 'ALL'}
  onChange={(event) => setParams((previous) => ({
    ...previous,
    categoryType: event.target.value as CategoryTypeFilter,
    page: 0,
  }))}
  className="h-11 rounded-control border border-line bg-surface px-4 text-sm text-ink outline-none transition-colors hover:border-brand focus:border-brand"
>
  <option value="ALL">Tất cả loại</option>
  <option value="INCOME">Thu nhập</option>
  <option value="EXPENSE">Chi tiêu</option>
</select>
         <Button onClick={() => setFormState({ category: null })}>
            <Plus size={18} />
            Thêm danh mục
            </Button>
        </div>

        <div className="flex items-center justify-between gap-3">
          <p className="text-sm text-ink-secondary">
            Tổng số: <span className="font-semibold text-ink">{data?.totalElements ?? '—'}</span> danh mục
          </p>
          {(keyword.trim() !== '' || (params.categoryType ?? 'ALL') !== 'ALL') && (
            <button type="button" onClick={handleResetFilters}
            className="text-sm font-medium text-brand hover:underline">
              Xóa bộ lọc
              </button>
            )}
        </div>

        {isPending ? (
          <div className="flex min-h-64 flex-col items-center justify-center gap-3">
            <LoaderCircle size={30} className="animate-spin text-brand" />
            <p className="text-sm text-ink-secondary">Đang tải danh mục...</p>
          </div>
        ) : isError ? (
          <div className="flex min-h-64 flex-col items-center justify-center gap-3 text-center">
            <AlertCircle size={30} className="text-danger" />
            <h2 className="font-semibold text-ink">Không thể tải danh mục</h2>
            <p className="text-sm text-ink-secondary">{getApiErrorMessage(error)}</p>
            <Button variant="secondary" onClick={() => void refetch()}>Thử lại</Button>
          </div>
        ) : data ? (
          <>
          <CategoryTable
          categories={data.items}
          onEdit={(category) => setFormState({ category })}
          onDelete={setDeleteTarget}
          />

            <div className="flex flex-wrap items-center justify-between gap-4">
              <p className="text-sm text-ink-secondary">
                Hiển thị {firstItem}–{lastItem} / {data.totalElements} danh mục
              </p>
              {data.totalPages > 1 && (
                <Pagination
                  currentPage={data.page + 1}
                  pageSize={data.size}
                  totalItems={data.totalElements}
                  onPageChange={(page) => setParams((previous) => ({
                    ...previous, page: page - 1,
                  }))}
                />
              )}
            </div>
          </>
        ) : null}
      </Card>
      {formState && (
        <CategoryFormModal
          category={formState.category}
          onClose={() => setFormState(null)}
          onSubmit={handleSaveCategory}
        />
      )}

      {deleteTarget && (
        <CategoryDeleteModal
          category={deleteTarget}
          onClose={() => setDeleteTarget(null)}
          onConfirm={handleDeleteCategory}
        />
      )}
    </div>
  )
}
