
import { ChevronLeft, ChevronRight } from 'lucide-react'
import Button from './Button'

interface PaginationProps {
  currentPage: number
  pageSize: number
  totalItems: number
  onPageChange: (page: number) => void
}

export default function Pagination({
  currentPage,
  pageSize,
  totalItems,
  onPageChange,
}: PaginationProps) {
  const totalPages = Math.max(
    1,
    Math.ceil(totalItems / pageSize)
  )

  const startItem =
    totalItems === 0
      ? 0
      : (currentPage - 1) * pageSize + 1

  const endItem = Math.min(
    currentPage * pageSize,
    totalItems
  )

  const visiblePages = Array.from(
    new Set([
      1,
      currentPage - 1,
      currentPage,
      currentPage + 1,
      totalPages,
    ])
  )
    .filter((page) => page >= 1 && page <= totalPages)
    .sort((a, b) => a - b)

  return (
    <div className="flex flex-wrap items-center justify-between gap-4">
      <p className="text-sm text-ink-secondary">
        Hiển thị {startItem}–{endItem} trên {totalItems} kết quả
      </p>

      <nav
        aria-label="Phân trang"
        className="flex items-center gap-2"
      >
        <Button
          variant="secondary"
          size="sm"
          disabled={currentPage <= 1}
          onClick={() => onPageChange(currentPage - 1)}
          aria-label="Trang trước"
        >
          <ChevronLeft size={18} />
        </Button>

        {visiblePages.map((page, index) => (
          <div key={page} className="flex items-center gap-2">
            {index > 0 &&
              page - visiblePages[index - 1] > 1 && (
                <span className="text-ink-secondary">
                  ...
                </span>
              )}

            <Button
              variant={
                currentPage === page
                  ? 'primary'
                  : 'secondary'
              }
              size="sm"
              aria-current={
                currentPage === page ? 'page' : undefined
              }
              aria-label={`Trang ${page}`}
              onClick={() => onPageChange(page)}
            >
              {page}
            </Button>
          </div>
        ))}

        <Button
          variant="secondary"
          size="sm"
          disabled={currentPage >= totalPages}
          onClick={() => onPageChange(currentPage + 1)}
          aria-label="Trang tiếp theo"
        >
          <ChevronRight size={18} />
        </Button>
      </nav>
    </div>
  )
}
