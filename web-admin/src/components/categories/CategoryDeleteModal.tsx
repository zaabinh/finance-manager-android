
import { useState } from 'react'
import { Trash2, LoaderCircle } from 'lucide-react'
import Modal from '../ui/Modal'
import Button from '../ui/Button'
import CategoryIcon from './CategoryIcon'
import { getApiErrorMessage } from '../../utils/apiError'
import type { DefaultCategory } from '../../types/defaultCategory'

interface CategoryDeleteModalProps {
  category: DefaultCategory
  onClose: () => void
  onConfirm: () => Promise<void>
}

export default function CategoryDeleteModal({ category, onClose, onConfirm }: CategoryDeleteModalProps) {
  const [isDeleting, setIsDeleting] = useState(false)
  const [error, setError] = useState('')

  async function handleDelete() {
    if (isDeleting) return
    setIsDeleting(true)
    setError('')
    try {
      await onConfirm()
    } catch (error) {
      setError(getApiErrorMessage(error))
    } finally {
      setIsDeleting(false)
    }
  }

  return (
    <Modal open title="Xóa danh mục" onClose={() => { if (!isDeleting) onClose() }}>
      <div className="space-y-4">
        <p className="text-sm text-ink-secondary">
          Bạn có chắc chắn muốn xóa danh mục này không?
        </p>
        <div className="flex items-center gap-3 rounded-control border border-line p-4">
          <CategoryIcon iconKey={category.iconKey} colorHex={category.colorHex} />
          <div>
            <p className="font-semibold text-ink">{category.name}</p>
            <p className={`text-sm ${category.categoryType === 'INCOME' ? 'text-success' : 'text-danger'}`}>
              {category.categoryType === 'INCOME' ? 'Thu nhập' : 'Chi tiêu'}
            </p>
          </div>
        </div>
        <p className="rounded-control bg-warning-bg p-3 text-sm text-warning">
          Thao tác này không ảnh hưởng đến danh mục và giao dịch hiện có của người dùng.
        </p>
        {error && <p role="alert" className="rounded-control bg-danger-bg p-3 text-sm text-danger">{error}</p>}
        <div className="flex justify-end gap-3 border-t border-line pt-4">
          <Button variant="secondary" disabled={isDeleting} onClick={onClose}>Hủy</Button>
          <Button variant="danger" disabled={isDeleting} onClick={() => void handleDelete()}>
            {isDeleting ? <LoaderCircle size={18} className="animate-spin" /> : <Trash2 size={18} />}
            Xóa danh mục
          </Button>
        </div>
      </div>
    </Modal>
  )
}
