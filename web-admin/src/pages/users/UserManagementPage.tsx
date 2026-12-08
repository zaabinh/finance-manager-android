import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'

import {
  AlertCircle,
  LoaderCircle,
  RefreshCw,
} from 'lucide-react'

import Button from '../../components/ui/Button'
import Card from '../../components/ui/Card'
import Pagination from '../../components/ui/Pagination'

import UserFilters from '../../components/users/UserFilters'
import UserTable from '../../components/users/UserTable'

import { useUsers } from '../../hooks/useUsers'
import { getApiErrorMessage } from '../../utils/apiError'

import type {
  UserListParams,
  UserStatusFilter,
} from '../../types/user'

const PAGE_SIZE = 5
const SEARCH_DELAY = 400

const numberFormatter = new Intl.NumberFormat('vi-VN')

export default function UserManagementPage() {
  const navigate = useNavigate()

  const [keyword, setKeyword] = useState('')

  const [params, setParams] = useState<UserListParams>({
    page: 0,
    size: PAGE_SIZE,
    keyword: '',
    status: 'ALL',
  })

  useEffect(() => {
    const timeoutId = window.setTimeout(() => {
      const normalizedKeyword = keyword.trim()

      setParams((previous) => {
        if (previous.keyword === normalizedKeyword) {
          return previous
        }

        return {
          ...previous,
          keyword: normalizedKeyword,
          page: 0,
        }
      })
    }, SEARCH_DELAY)

    return () => window.clearTimeout(timeoutId)
  }, [keyword])

  const {
    data,
    error,
    isPending,
    isError,
    isFetching,
    refetch,
  } = useUsers(params)

  function handleStatusChange(status: UserStatusFilter) {
    setParams((previous) => ({
      ...previous,
      status,
      keyword: keyword.trim(),
      page: 0,
    }))
  }

  function handlePageChange(page: number) {
    setParams((previous) => ({
      ...previous,
      page: page - 1,
    }))
  }

  function handleResetFilters() {
    setKeyword('')

    setParams({
      page: 0,
      size: PAGE_SIZE,
      keyword: '',
      status: 'ALL',
    })
  }

  const hasFilters =
    keyword.trim() !== '' ||
    params.status !== 'ALL'

  const firstItem =
    data && data.items.length > 0
      ? data.page * data.size + 1
      : 0

  const lastItem =
    data && data.items.length > 0
      ? data.page * data.size + data.items.length
      : 0

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-ink">
            Người dùng
          </h1>

          <p className="mt-2 text-sm text-ink-secondary">
            Quản lý danh sách người dùng trong hệ thống
          </p>
        </div>

        <Button
          variant="secondary"
          disabled={isFetching}
          onClick={() => void refetch()}
        >
          <RefreshCw
            size={17}
            className={isFetching ? 'animate-spin' : ''}
          />

          Làm mới
        </Button>
      </div>

      <Card className="space-y-5 p-5">
        <UserFilters
          keyword={keyword}
          status={params.status}
          onKeywordChange={setKeyword}
          onStatusChange={handleStatusChange}
        />

        <div className="flex flex-wrap items-center justify-between gap-3">
          <p className="text-sm text-ink-secondary">
            Tổng số:{' '}
            <span className="font-semibold text-ink">
              {data
                ? numberFormatter.format(data.totalElements)
                : '—'}
            </span>{' '}
            người dùng
          </p>

          {hasFilters && (
            <button
              type="button"
              onClick={handleResetFilters}
              className="text-sm font-medium text-brand hover:underline"
            >
              Xóa bộ lọc
            </button>
          )}
        </div>

        {isPending ? (
          <div className="flex min-h-64 flex-col items-center justify-center gap-3">
            <LoaderCircle
              size={30}
              className="animate-spin text-brand"
            />

            <p className="text-sm text-ink-secondary">
              Đang tải danh sách người dùng...
            </p>
          </div>
        ) : isError ? (
          <div className="flex min-h-64 flex-col items-center justify-center gap-3 text-center">
            <div className="flex size-12 items-center justify-center rounded-full bg-danger-bg text-danger">
              <AlertCircle size={24} />
            </div>

            <h2 className="font-semibold text-ink">
              Không thể tải danh sách người dùng
            </h2>

            <p className="text-sm text-ink-secondary">
              {getApiErrorMessage(error)}
            </p>

            <Button
              variant="secondary"
              onClick={() => void refetch()}
            >
              Thử lại
            </Button>
          </div>
        ) : data ? (
          <>
            <UserTable
              users={data.items}
              page={data.page}
              size={data.size}
              onViewUser={(user) => navigate(`/users/${user.id}`)}
            />

            <div className="flex flex-wrap items-center justify-between gap-4">
              <p className="text-sm text-ink-secondary">
                Hiển thị {firstItem}–{lastItem} /{' '}
                {numberFormatter.format(data.totalElements)}
                {' '}người dùng
              </p>

              {data.totalPages > 1 && (
                <Pagination
                  currentPage={data.page + 1}
                  pageSize={data.size}
                  totalItems={data.totalElements}
                  onPageChange={handlePageChange}
                />
              )}
            </div>
          </>
        ) : null}
      </Card>
    </div>
  )
}
