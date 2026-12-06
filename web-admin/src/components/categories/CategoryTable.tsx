
import { Pencil, Trash2 } from 'lucide-react'
import DataTable from '../ui/DataTable'
import CategoryIcon from './CategoryIcon'
import type { Column } from '../ui/DataTable'
import type { DefaultCategory } from '../../types/defaultCategory'

interface CategoryTableProps {
  categories: DefaultCategory[]
  onEdit?: (category: DefaultCategory) => void
  onDelete?: (category: DefaultCategory) => void
}

export default function CategoryTable({ categories, onEdit, onDelete }: CategoryTableProps) {
  const columns: Column<DefaultCategory>[] = [
    {
      key: 'iconKey',
      header: 'Icon',
      render: (category) => (
        <CategoryIcon iconKey={category.iconKey} colorHex={category.colorHex} />
      ),
    },
    {
      key: 'name',
      header: 'Tên danh mục',
      render: (category) => (
        <span className="font-medium text-ink">{category.name}</span>
      ),
    },
    {
      key: 'categoryType',
      header: 'Loại',
      render: (category) => (
        <span className={`font-medium ${
          category.categoryType === 'INCOME' ? 'text-success' : 'text-danger'
        }`}>
          {category.categoryType === 'INCOME' ? 'Thu nhập' : 'Chi tiêu'}
        </span>
      ),
    },
    {
      key: 'actions',
      header: 'Thao tác',
      render: (category) => (
        <div className="flex items-center gap-2">
          <button
            type="button"
            title="Sửa danh mục"
            aria-label={`Sửa ${category.name}`}
            disabled={!onEdit}
            onClick={() => onEdit?.(category)}
            className="flex size-9 items-center justify-center rounded-control text-brand hover:bg-brand-subtle disabled:cursor-not-allowed disabled:opacity-40"
          >
            <Pencil size={18} />
          </button>
          <button
            type="button"
            title="Xóa danh mục"
            aria-label={`Xóa ${category.name}`}
            disabled={!onDelete}
            onClick={() => onDelete?.(category)}
            className="flex size-9 items-center justify-center rounded-control text-danger hover:bg-danger-bg disabled:cursor-not-allowed disabled:opacity-40"
          >
            <Trash2 size={18} />
          </button>
        </div>
      ),
    },
  ]

  return (
    <DataTable
      columns={columns}
      data={categories}
      rowKey={(category) => category.id}
      emptyMessage="Không tìm thấy danh mục phù hợp."
    />
  )
}
