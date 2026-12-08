import {
  Coffee, Car, Ticket, ShoppingBag, Receipt, Heart,
  Briefcase, Gift, GraduationCap, Ellipsis,
} from 'lucide-react'

export const CATEGORY_ICONS = [
  { key: 'coffee', label: 'Ăn uống', icon: Coffee, color: '#9B5A0B' },
  { key: 'car', label: 'Di chuyển', icon: Car, color: '#2E68B5' },
  { key: 'ticket', label: 'Giải trí', icon: Ticket, color: '#7A4FB3' },
  { key: 'shopping_bag', label: 'Mua sắm', icon: ShoppingBag, color: '#7A4FB3' },
  { key: 'receipt', label: 'Hóa đơn', icon: Receipt, color: '#C2410C' },
  { key: 'heart', label: 'Sức khỏe', icon: Heart, color: '#B73E36' },
  { key: 'briefcase', label: 'Công việc', icon: Briefcase, color: '#287B47' },
  { key: 'gift', label: 'Quà tặng', icon: Gift, color: '#1F7A7A' },
  { key: 'school', label: 'Giáo dục', icon: GraduationCap, color: '#2E68B5' },
  { key: 'more_horiz', label: 'Khác', icon: Ellipsis, color: '#5D6C62' },
] as const

export function getCategoryIcon(iconKey: string) {
  return CATEGORY_ICONS.find((item) => item.key === iconKey)
    ?? CATEGORY_ICONS[CATEGORY_ICONS.length - 1]
}