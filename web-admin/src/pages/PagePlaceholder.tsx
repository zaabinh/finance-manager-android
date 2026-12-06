
import Card from '../components/ui/Card'

interface PagePlaceholderProps {
  title: string
  description?: string
}

export default function PagePlaceholder({
  title,
  description = 'Nội dung chức năng sẽ được triển khai tại đây.',
}: PagePlaceholderProps) {
  return (
    <div>
      <h1 className="text-3xl font-bold text-ink">
        {title}
      </h1>

      <p className="mt-2 text-ink-secondary">
        Chào mừng bạn đến với hệ thống quản trị Đồng.
      </p>

      <Card className="mt-8">
        <h2 className="text-xl font-semibold">
          {title}
        </h2>

        <p className="mt-2 text-ink-secondary">
          {description}
        </p>
      </Card>
    </div>
  )
}
