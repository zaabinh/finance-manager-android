
import AdminProfileCard from '../../components/settings/AdminProfileCard'
import ChangePasswordForm from '../../components/settings/ChangePasswordForm'

export default function SettingsPage() {
  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-3xl font-bold text-ink">Cài đặt</h1>
        <p className="mt-2 text-sm text-ink-secondary">
          Quản lý thông tin tài khoản và bảo mật
        </p>
      </div>
      <AdminProfileCard />
      <ChangePasswordForm />
    </div>
  )
}
