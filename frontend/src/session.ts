const TOKEN_KEY = 'education_access_token'
const LEGACY_USER_KEY = 'education_current_user'

// Each tab owns its current session. A late 401 must not log out a newer login.
export function createSession(storage: Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>, send = fetch) {
  let token = storage.getItem(TOKEN_KEY)
  let onExpired: (() => void) | undefined

  function clear() {
    if (storage.getItem(TOKEN_KEY) === token) {
      storage.removeItem(TOKEN_KEY)
      storage.removeItem(LEGACY_USER_KEY)
    }
    token = null
  }

  return {
    get token() { return token },
    start(next: string) {
      storage.setItem(TOKEN_KEY, next)
      storage.removeItem(LEGACY_USER_KEY)
      token = next
    },
    clear,
    subscribeToExpiry(callback: () => void) {
      onExpired = callback
      return () => { onExpired = undefined }
    },
    async fetch(url: string, bearer?: string, options?: RequestInit) {
      const headers = new Headers(options?.headers)
      if (bearer) headers.set('Authorization', `Bearer ${bearer}`)
      const response = await send(url, { ...options, headers })
      if (response.status === 401 && bearer && token === bearer) {
        clear()
        onExpired?.()
      }
      return response
    },
  }
}
