
import { getCategoryIcon } from '../../constants/categoryIcons'

interface CategoryIconProps {
  iconKey: string
  colorHex?: string | null
  size?: number
}

export default function CategoryIcon({ iconKey, colorHex, size = 40 }: CategoryIconProps) {
  const config = getCategoryIcon(iconKey)
  const Icon = config.icon
  const color = colorHex && /^#[0-9a-fA-F]{6}$/.test(colorHex)
    ? colorHex : config.color

  return (
    <span
      className="inline-flex shrink-0 items-center justify-center rounded-full"
      style={{ width: size, height: size, color, backgroundColor: `${color}20` }}
      aria-hidden="true"
    >
      <Icon size={Math.round(size * 0.5)} strokeWidth={2} />
    </span>
  )
}
