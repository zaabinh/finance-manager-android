
import { useState } from 'react'
import type { FormEvent } from 'react'
import { Plus, Save, LoaderCircle } from 'lucide-react'
import Modal from '../ui/Modal'
import Button from '../ui/Button'
import Input from '../ui/Input'
import IconPicker from './IconPicker'
import { getApiErrorMessage } from '../../utils/apiError'
import { CATEGORY_ICONS } from '../../constants/categoryIcons'
import type {
  DefaultCategory, DefaultCategoryRequest, CategoryType,
} from '../../types/defaultCategory'

interface CategoryFormModalProps {
  category: DefaultCategory | null
  onClose: () => void
  onSubmit: (data: DefaultCategoryRequest) => Promise<void>
}

export default function CategoryFormModal({ category, onClose, onSubmit }: CategoryFormModalProps) {
  const isEditing = category !== null
  const [name, setName] = useState(category?.name ?? '')
  const [categoryType, setCategoryType] = useState<CategoryType>(category?.categoryType ?? 'EXPENSE')
  const [iconKey, setIconKey] = useState(category?.iconKey ?? CATEGORY_ICONS[0].key)
  const [colorHex, setColorHex] = useState<string | null>(
    category ? category.colorHex : CATEGORY_ICONS[0].color
  )
  const [error, setError] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (isSubmitting) return

    const normalizedName = name.trim()
    if (!normalizedName || normalizedName.length > 100) {
      setError('Tên danh mục phải từ 1 đến 100 ký tự.')
      return
    }

    if (!CATEGORY_ICONS.some((item) => item.key === iconKey)) {
      setError('Vui lòng chọn icon hợp lệ.')
      return
    }

    setError('')
    setIsSubmitting(true)

    try {
      await onSubmit({ name: normalizedName, categoryType, iconKey, colorHex })
    } catch (error) {
      setError(getApiErrorMessage(error))
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <Modal
      open
      title={isEditing ? 'Sửa danh mục' : 'Thêm danh mục'}
      onClose={() => { if (!isSubmitting) onClose() }}
    >
      <form onSubmit={handleSubmit} className="space-y-5">
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Input
            label="Tên danh mục"
            placeholder="Nhập tên danh mục"
            value={name}
            maxLength={100}
            disabled={isSubmitting}
            onChange={(event) => setName(event.target.value)}
          />

          <div className="space-y-2">
            <label htmlFor="category-type" className="text-sm font-medium text-ink">
              Loại
            </label>
            <select
              id="category-type"
              value={categoryType}
              disabled={isSubmitting}
              onChange={(event) => setCategoryType(event.target.value as CategoryType)}
              className="h-11 w-full rounded-control border border-line bg-surface px-3 text-sm text-ink outline-none focus:border-brand"
            >
              <option value="EXPENSE">Chi tiêu</option>
              <option value="INCOME">Thu nhập</option>
            </select>
          </div>
        </div>

        <IconPicker
          value={iconKey}
          disabled={isSubmitting}
          onChange={(key, color) => {
            setIconKey(key)
            setColorHex(color)
          }}
        />

        {error && (
          <p role="alert" className="rounded-control bg-danger-bg p-3 text-sm text-danger">
            {error}
          </p>
        )}

        <div className="flex justify-end gap-3 border-t border-line pt-4">
          <Button type="button" variant="secondary" disabled={isSubmitting} onClick={onClose}>
            Hủy
          </Button>
          <Button type="submit" disabled={isSubmitting}>
            {isSubmitting ? <LoaderCircle size={18} className="animate-spin" />
              : isEditing ? <Save size={18} /> : <Plus size={18} />}
            {isEditing ? 'Lưu thay đổi' : 'Thêm danh mục'}
          </Button>
        </div>
      </form>
    </Modal>
  )
}
