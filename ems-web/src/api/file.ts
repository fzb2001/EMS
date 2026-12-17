import { http } from '@/api/http'
import type { UploadResult } from '@/types'

export function uploadImage(file: File): Promise<UploadResult> {
  const form = new FormData()
  form.append('file', file)
  return http.post<UploadResult>('/files/upload', form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}
