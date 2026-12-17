const TOKEN_KEY = 'ems_token'
const USER_KEY = 'ems_user'

function storage(): Storage | null {
  try {
    return typeof globalThis.localStorage !== 'undefined' ? globalThis.localStorage : null
  } catch {
    return null
  }
}

export function getToken(): string {
  return storage()?.getItem(TOKEN_KEY) ?? ''
}

export function setToken(token: string): void {
  storage()?.setItem(TOKEN_KEY, token)
}

export function getStoredUser<T>(): T | null {
  const raw = storage()?.getItem(USER_KEY)
  if (!raw) {
    return null
  }
  try {
    return JSON.parse(raw) as T
  } catch {
    return null
  }
}

export function setStoredUser(user: unknown): void {
  storage()?.setItem(USER_KEY, JSON.stringify(user))
}

export function clearAuthStorage(): void {
  const store = storage()
  store?.removeItem(TOKEN_KEY)
  store?.removeItem(USER_KEY)
}
