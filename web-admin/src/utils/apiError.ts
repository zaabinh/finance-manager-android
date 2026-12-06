
import axios from 'axios'
import type { ApiErrorResponse } from '../types/api'

export function getApiErrorMessage(error: unknown): string {
  if (axios.isAxiosError<ApiErrorResponse>(error)) {
    if (error.code === 'ECONNABORTED') {
      return 'Kết nối quá thời gian chờ. Vui lòng thử lại.'
    }

    if (!error.response) {
      return 'Không thể kết nối đến máy chủ.'
    }

    switch (error.response.status) {
      case 400:
        return 'Dữ liệu không hợp lệ.'

      case 401:
        return 'Thông tin xác thực không hợp lệ hoặc phiên đăng nhập đã hết hạn.'

      case 403:
        return 'Bạn không có quyền thực hiện thao tác này.'

      case 404:
        return 'Không tìm thấy dữ liệu yêu cầu.'

      case 409:
        return 'Dữ liệu đã tồn tại hoặc xảy ra xung đột.'

      case 429:
        return 'Bạn thao tác quá nhiều lần. Vui lòng thử lại sau.'

      case 500:
        return 'Máy chủ đang gặp sự cố.'

      case 503:
        return 'Dịch vụ tạm thời không khả dụng.'

      default:
        return 'Yêu cầu không thành công. Vui lòng thử lại.'
    }
  }

  if (error instanceof Error) {
    return error.message
  }

  return 'Đã xảy ra lỗi không xác định.'
}
