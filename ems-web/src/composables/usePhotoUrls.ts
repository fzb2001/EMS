import { onScopeDispose, reactive } from 'vue'
import { fetchPhotoBlob } from '@/api/file'

const UPLOAD_PREFIX = '/uploads/'

/** 把接口返回的 /uploads/... 存储路径转换为照片接口所需的相对路径 */
export function toPhotoPath(photo: string): string {
  return photo.startsWith(UPLOAD_PREFIX) ? photo.slice(UPLOAD_PREFIX.length) : photo
}

/**
 * 维修照片属于敏感数据，不再通过公开静态目录访问。
 * 这里用带 JWT 的请求拉取图片并转成 blob URL，供 <el-image> 展示与预览。
 */
export function usePhotoUrls() {
  const urls = reactive<Record<string, string>>({})
  const pending = new Set<string>()

  function ensure(photo: string): void {
    if (!photo || photo in urls || pending.has(photo)) return
    pending.add(photo)
    fetchPhotoBlob(toPhotoPath(photo))
      .then((blob) => {
        urls[photo] = URL.createObjectURL(blob)
      })
      .catch(() => {
        urls[photo] = ''
      })
      .finally(() => {
        pending.delete(photo)
      })
  }

  function urlOf(photo: string): string {
    ensure(photo)
    return urls[photo] ?? ''
  }

  function previewList(photos: string[] | null | undefined): string[] {
    return (photos ?? []).map((photo) => urlOf(photo)).filter(Boolean)
  }

  function previewIndex(photos: string[] | null | undefined, photo: string): number {
    return previewList(photos).indexOf(urls[photo] ?? '')
  }

  onScopeDispose(() => {
    for (const url of Object.values(urls)) {
      if (url) URL.revokeObjectURL(url)
    }
  })

  return { urlOf, previewList, previewIndex }
}
