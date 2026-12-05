
export interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
  code: number
}

export interface FieldError {
  field: string
  message: string
}

export interface ApiErrorResponse {
  timestamp: string
  status: number
  errorCode: string
  message: string
  path: string
  fieldErrors: FieldError[]
}
