
import { CATEGORY_ICONS } from '../../constants/categoryIcons'
import CategoryIcon from './CategoryIcon'

interface IconPickerProps {
  value: string
  onChange: (iconKey: string, colorHex: string) => void
  disabled?: boolean
}

export default function IconPicker({ value, onChange, disabled = false }: IconPickerProps) {
  return (
    <div className="space-y-2">
      <p className="text-sm font-medium text-ink">Icon</p>

      <div className="flex flex-wrap gap-2" role="group" aria-label="Chọn icon danh mục">
        {CATEGORY_ICONS.map((item) => (
          <button
            key={item.key}
            type="button"
            title={item.label}
            aria-label={item.label}
            aria-pressed={value === item.key}
            disabled={disabled}
            onClick={() => onChange(item.key, item.color)}
            className={`rounded-full border-2 p-1 transition-all disabled:opacity-50 ${
              value === item.key
                ? 'border-brand bg-brand-subtle'
                : 'border-transparent hover:border-line-strong'
            }`}
          >
            <CategoryIcon iconKey={item.key} size={40} />
          </button>
        ))}
      </div>
    </div>
  )
}
