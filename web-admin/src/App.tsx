
import { useState } from 'react'
import Card from './components/ui/Card'
import Badge from './components/ui/Badge'
import DataTable from './components/ui/DataTable'
import Pagination from './components/ui/Pagination'
import type { Column } from './components/ui/DataTable'

interface User {
  id: number
  name: string
  email: string
}

const users: User[] = Array.from(
  { length: 48 },
  (_, index) => ({
    id: index + 1,
    name: `Người dùng ${index + 1}`,
    email: `user${index + 1}@example.com`,
  })
)

const columns: Column<User>[] = [
  {
    key: 'id',
    header: 'ID',
    render: (user) => user.id,
  },
  {
    key: 'name',
    header: 'Tên người dùng',
    render: (user) => user.name,
  },
  {
    key: 'email',
    header: 'Email',
    render: (user) => user.email,
  },
  {
    key: 'status',
    header: 'Trạng thái',
    render: () => (
      <Badge variant="success" dot>
        Hoạt động
      </Badge>
    ),
  },
]

function App() {
  const [currentPage, setCurrentPage] = useState(1)
  const pageSize = 10

  const startIndex = (currentPage - 1) * pageSize

  const paginatedUsers = users.slice(
    startIndex,
    startIndex + pageSize
  )

  return (
    <main className="min-h-screen bg-canvas p-8">
      <h1 className="text-3xl font-bold text-brand">
        Đồng - Design System
      </h1>

      <p className="mt-2 text-ink-secondary">
        Kiểm tra component Pagination
      </p>

      <Card className="mt-8">
        <h2 className="mb-5 text-xl font-semibold">
          Danh sách người dùng
        </h2>

        <DataTable
          columns={columns}
          data={paginatedUsers}
          rowKey={(user) => user.id}
        />

        <div className="mt-5">
          <Pagination
            currentPage={currentPage}
            pageSize={pageSize}
            totalItems={users.length}
            onPageChange={setCurrentPage}
          />
        </div>
      </Card>
    </main>
  )
}

export default App
