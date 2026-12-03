import http, { unwrap } from './http'
import type { FileAsset } from '@/types/order'

const CHUNK_UPLOAD_THRESHOLD = 10 * 1024 * 1024
const CHUNK_UPLOAD_CONCURRENCY = 3
const CHUNK_RETRY_COUNT = 3

interface UploadSession {
  uploadId: string
  fileName: string
  totalSize: number
  chunkSize: number
  totalChunks: number
  uploadedChunks: number
  uploadedChunkIndexes: number[]
  status: string
  expiresAt: string
}

function uploadSmallFile(
  file: File,
  onProgress?: (percent: number) => void,
): Promise<FileAsset> {
  const formData = new FormData()
  formData.append('file', file)

  return unwrap<FileAsset>(
    http.post('/files/upload', formData, {
      timeout: 0,
      onUploadProgress: (event) => {
        if (event.total) {
          onProgress?.(Math.round((event.loaded / event.total) * 100))
        }
      },
    }),
  )
}

function initUploadSession(file: File): Promise<UploadSession> {
  return unwrap<UploadSession>(
    http.post('/files/uploads', {
      fileName: file.name,
      fileSize: file.size,
      contentType: file.type || 'application/octet-stream',
    }),
  )
}

function getUploadSession(uploadId: string): Promise<UploadSession> {
  return unwrap<UploadSession>(
    http.post('/files/queryUpload', { uploadId }),
  )
}

function uploadChunk(
  uploadId: string,
  chunkIndex: number,
  chunk: Blob,
): Promise<UploadSession> {
  const formData = new FormData()
  formData.append('metadata', JSON.stringify({ uploadId, chunkIndex }))
  formData.append('chunk', chunk, 'chunk.part')

  return unwrap<UploadSession>(
    http.post('/files/uploadChunk', formData, { timeout: 0 }),
  )
}

function completeUpload(uploadId: string): Promise<FileAsset> {
  return unwrap<FileAsset>(
    http.post('/files/completeUpload', { uploadId }),
  )
}

function abortUpload(uploadId: string): Promise<void> {
  return unwrap<void>(
    http.post('/files/abortUpload', { uploadId }),
  )
}

function uploadResumeKey(file: File) {
  return `oc-upload:${file.name}:${file.size}:${file.lastModified}`
}

function chunkLengthAt(session: UploadSession, index: number) {
  return Math.min(
    session.chunkSize,
    session.totalSize - index * session.chunkSize,
  )
}

function delay(ms: number) {
  return new Promise((resolve) => window.setTimeout(resolve, ms))
}

async function uploadLargeFile(
  file: File,
  onProgress?: (percent: number) => void,
): Promise<FileAsset> {
  const resumeKey = uploadResumeKey(file)
  let session: UploadSession | null = null

  // 刷新页面后优先复用 48 小时内的上传会话
  const storedUploadId = localStorage.getItem(resumeKey)
  if (storedUploadId) {
    try {
      const existing = await getUploadSession(storedUploadId)
      if (existing.status === 'UPLOADING' && existing.totalSize === file.size) {
        session = existing
      } else {
        localStorage.removeItem(resumeKey)
      }
    } catch {
      localStorage.removeItem(resumeKey)
    }
  }

  if (!session) {
    session = await initUploadSession(file)
    localStorage.setItem(resumeKey, session.uploadId)
  }

  const currentSession: UploadSession = session
  const uploaded = new Set(currentSession.uploadedChunkIndexes)
  let uploadedBytes = currentSession.uploadedChunkIndexes.reduce(
    (total, index) => total + chunkLengthAt(currentSession, index),
    0,
  )
  onProgress?.(Math.round((uploadedBytes / file.size) * 100))

  const pendingIndexes = Array.from(
    { length: currentSession.totalChunks },
    (_, index) => index,
  ).filter((index) => !uploaded.has(index))

  let cursor = 0

  async function uploadNext() {
    while (cursor < pendingIndexes.length) {
      const index = pendingIndexes[cursor]
      cursor += 1
      const start = index * currentSession.chunkSize
      const chunk = file.slice(start, start + currentSession.chunkSize)

      let lastError: unknown
      for (let attempt = 0; attempt < CHUNK_RETRY_COUNT; attempt += 1) {
        try {
          await uploadChunk(currentSession.uploadId, index, chunk)
          uploadedBytes += chunk.size
          onProgress?.(Math.round((uploadedBytes / file.size) * 100))
          lastError = undefined
          break
        } catch (error) {
          lastError = error
          if (attempt < CHUNK_RETRY_COUNT - 1) {
            await delay(400 * (attempt + 1))
          }
        }
      }

      if (lastError) {
        throw lastError
      }
    }
  }

  try {
    await Promise.all(
      Array.from(
        { length: Math.min(CHUNK_UPLOAD_CONCURRENCY, pendingIndexes.length) },
        () => uploadNext(),
      ),
    )
    const asset = await completeUpload(currentSession.uploadId)
    localStorage.removeItem(resumeKey)
    onProgress?.(100)
    return asset
  } catch (error) {
    // 保留 uploadId，用户下次选择同一文件可以继续上传
    throw error
  }
}

export async function uploadFile(
  file: File,
  onProgress?: (percent: number) => void,
): Promise<FileAsset> {
  if (file.size > CHUNK_UPLOAD_THRESHOLD) {
    return uploadLargeFile(file, onProgress)
  }
  return uploadSmallFile(file, onProgress)
}

export async function downloadFile(fileId: number): Promise<Blob> {
  const response = await http.get(`/files/${fileId}/download`, {
    responseType: 'blob',
    timeout: 0,
  })
  return response.data as Blob
}

export async function previewFile(fileId: number): Promise<Blob> {
  const response = await http.get(`/files/${fileId}/preview`, {
    responseType: 'blob',
    timeout: 0,
  })
  return response.data as Blob
}

export async function cancelLargeUpload(file: File): Promise<void> {
  const key = uploadResumeKey(file)
  const uploadId = localStorage.getItem(key)
  if (!uploadId) return
  try {
    await abortUpload(uploadId)
  } finally {
    localStorage.removeItem(key)
  }
}
