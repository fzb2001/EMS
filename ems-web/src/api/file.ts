import { http } from '@/api/http'
import type { UploadResult } from '@/types'

export function uploadImage(file: File): Promise<UploadResult> {
  const form = new FormData()
  form.append('file', file)
  return http.post<UploadResult>('/files/upload', form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

/** 经鉴权接口读取报修/补充报修照片（path 为 /uploads/ 之后的相对路径） */
export function fetchPhotoBlob(path: string): Promise<Blob> {
  return http.get<Blob>('/files/photo', { path }, { responseType: 'blob' })
}
