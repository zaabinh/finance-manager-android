import NotificationDetailsModal from '../../components/notifications/NotificationDetailsModal'
import NotificationDeleteModal from '../../components/notifications/NotificationDeleteModal'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { RefreshCw, LoaderCircle, AlertCircle } from 'lucide-react'
import Button from '../../components/ui/Button'
import Card from '../../components/ui/Card'
import Pagination from '../../components/ui/Pagination'
import NotificationTable from '../../components/notifications/NotificationTable'
import NotificationFilters from '../../components/notifications/NotificationFilters'
import { useNotifications, useNotificationMutations } from '../../hooks/useNotifications'
import { getApiErrorMessage } from '../../utils/apiError'
import type { AdminNotification, NotificationParams } from '../../types/notification'

const PAGE_SIZE = 5
const SEARCH_DELAY = 400
const INITIAL_PARAMS: NotificationParams = {
  page: 0, size: PAGE_SIZE, keyword: '', targetType: 'ANY', period: 'ALL',
}

export default function NotificationPage() {
  const navigate = useNavigate()
  const [keyword, setKeyword] = useState('')
  const [params, setParams] = useState<NotificationParams>(INITIAL_PARAMS)
  const [viewId, setViewId] = useState<string | null>(null)
  const [deleteTarget, setDeleteTarget] = useState<AdminNotification | null>(null)
  const { deleteNotification } = useNotificationMutations()

  useEffect(() => {
    const timeoutId = window.setTimeout(() => {
      const search = keyword.trim()
      setParams((previous) => previous.keyword === search
        ? previous : { ...previous, keyword: search, page: 0 })
    }, SEARCH_DELAY)
    return () => window.clearTimeout(timeoutId)
  }, [keyword])

  const { data, error, isPending, isError, isFetching, refetch } = useNotifications(params)
  const firstItem = data?.items.length ? data.page * data.size + 1 : 0
  const lastItem = data?.items.length ? data.page * data.size + data.items.length : 0
  const hasFilters = keyword !== '' || params.targetType !== 'ANY' || params.period !== 'ALL'

  function handleResetFilters() {
    setKeyword('')
    setParams(INITIAL_PARAMS)
  }

  function handleView(notification: AdminNotification) {
  setViewId(notification.id)
}

function handleDelete(notification: AdminNotification) {
  setDeleteTarget(notification)
}

async function handleConfirmDelete() {
  if (!deleteTarget) return
  const shouldGoBack = data?.items.length === 1 && params.page > 0

  await deleteNotification.mutateAsync(deleteTarget.id)

  if (shouldGoBack) {
    setParams((previous) => ({ ...previous, page: Math.max(0, previous.page - 1) }))
  }
  setDeleteTarget(null)
}

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-ink">Thông báo</h1>
          <p className="mt-2 text-sm text-ink-secondary">Xem lịch sử thông báo hệ thống</p>
        </div>
        <Button variant="secondary" disabled={isFetching} onClick={() => void refetch()}>
          <RefreshCw size={17} className={isFetching ? 'animate-spin' : ''} />
          Làm mới
        </Button>
      </div>

      <Card className="space-y-5 p-5">
        <NotificationFilters
          keyword={keyword} targetType={params.targetType} period={params.period}
          onKeywordChange={setKeyword}
          onTargetTypeChange={(targetType) => setParams((previous) => ({ ...previous, targetType, page: 0 }))}
          onPeriodChange={(period) => setParams((previous) => ({ ...previous, period, page: 0 }))}
          onCreate={() => navigate('/notifications/create')}
        />

        <div className="flex items-center justify-between gap-3">
          <p className="text-sm text-ink-secondary">
            Tổng số: <span className="font-semibold text-ink">{data?.totalElements ?? '—'}</span> thông báo
          </p>
          {hasFilters && (
            <button type="button" onClick={handleResetFilters}
              className="text-sm font-medium text-brand hover:underline">
              Xóa bộ lọc
            </button>
          )}
        </div>

        {isPending ? (
          <div className="flex min-h-64 flex-col items-center justify-center gap-3">
            <LoaderCircle size={30} className="animate-spin text-brand" />
            <p className="text-sm text-ink-secondary">Đang tải thông báo...</p>
          </div>
        ) : isError ? (
          <div className="flex min-h-64 flex-col items-center justify-center gap-3 text-center">
            <AlertCircle size={30} className="text-danger" />
            <h2 className="font-semibold text-ink">Không thể tải thông báo</h2>
            <p className="text-sm text-ink-secondary">{getApiErrorMessage(error)}</p>
            <Button variant="secondary" onClick={() => void refetch()}>Thử lại</Button>
          </div>
        ) : data ? (
          <>
            <NotificationTable notifications={data.items} onView={handleView} onDelete={handleDelete} />
            <div className="flex flex-wrap items-center justify-between gap-4">
              <p className="text-sm text-ink-secondary">
                Hiển thị {firstItem}–{lastItem} / {data.totalElements} thông báo
              </p>
              {data.totalPages > 1 && (
                <Pagination currentPage={data.page + 1} pageSize={data.size}
                  totalItems={data.totalElements}
                  onPageChange={(page) => setParams((previous) => ({ ...previous, page: page - 1 }))} />
              )}
            </div>
          </>
        ) : null}
      </Card> {viewId && (
        <NotificationDetailsModal id={viewId} onClose={() => setViewId(null)} />
      )}

      {deleteTarget && (
        <NotificationDeleteModal
          notification={deleteTarget}
          onClose={() => setDeleteTarget(null)}
          onConfirm={handleConfirmDelete}
        />
      )}
    </div>
  )
}
