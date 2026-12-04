const API_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080/api/v1'

export type Account = { accountId: string; agency: string; accountNumber: string; accountType: string; currency: string; status: string; balance: number }
export type Profile = { customerId: string; fullName: string; email: string; phone?: string; birthDate?: string; status: string }
export type Entry = { transactionId: string; transactionType: string; entryType: string; status: string; amount: number; description?: string; createdAt: string }
export type PixKey = { id: string; keyType: string; keyValue: string; status: string; accountNumber: string; createdAt: string }
export type Charge = { id: string; amount: number; description?: string; payload: string; status: string; expiresAt: string; qrCodeUrl: string }
export type Transfer = { transferId: string; endToEndId: string; status: string; amount: number; description?: string; sourceAccountNumber: string; destinationAccountNumber: string; createdAt: string }

export class ApiError extends Error { constructor(message: string, readonly status?: number) { super(message) } }
export function getToken() { return localStorage.getItem('atlas_token') }
export function setToken(token: string | null) { token ? localStorage.setItem('atlas_token', token) : localStorage.removeItem('atlas_token') }

export async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = getToken()
  const headers = new Headers(init.headers)
  if (init.body && !(init.body instanceof FormData)) headers.set('Content-Type', 'application/json')
  if (token) headers.set('Authorization', `Bearer ${token}`)
  let response: Response
  try { response = await fetch(`${API_URL}${path}`, { ...init, headers }) }
  catch { throw new ApiError('Could not connect to the API. Check that the backend is running.') }
  if (response.status === 401 && path !== '/auth/login') { setToken(null); window.dispatchEvent(new Event('atlas:unauthorized')) }
  if (!response.ok) {
    let message = `Request failed (${response.status}).`
    try { const body = await response.json(); message = body.detail || body.message || body.title || message } catch { /* The response was not JSON. */ }
    throw new ApiError(message, response.status)
  }
  if (response.status === 204) return undefined as T
  const type = response.headers.get('content-type') || ''
  if (type.includes('image/')) return URL.createObjectURL(await response.blob()) as T
  return response.json() as Promise<T>
}

export const json = (method: string, body?: unknown, extraHeaders?: Record<string, string>): RequestInit => ({
  method,
  headers: extraHeaders,
  body: body === undefined ? undefined : JSON.stringify(body),
})

export const newIdempotencyKey = () => crypto.randomUUID()
