export type Status = 'BROUILLON' | 'EN_ATTENTE' | 'APPROUVEE' | 'REFUSEE' | 'ANNULEE'

export type LeaveType = { id: string; code: string; name: string }
export type Balance = { type: string; year: number; acquired: number; taken: number; pending: number; available: number }
export type LeaveRequest = {
  id: string
  type: string
  startDate: string
  endDate: string
  startHalfDay: boolean
  endHalfDay: boolean
  days: number
  reason: string | null
  status: Status
}
export type Period = { leaveTypeId: string; startDate: string; endDate: string; startHalfDay: boolean; endHalfDay: boolean }
export type Approval = {
  approvalId: string
  requestId: string
  employee: string
  type: string
  startDate: string
  endDate: string
  days: number
  reason: string | null
  step: number
}
export type Notification = { id: string; type: string; requestId: string | null; createdAt: string }
export type Employee = { id: string; matricule: string; firstName: string; lastName: string; position: string | null; hireDate: string }
export type EmployeePage = { items: Employee[]; total: number }

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message)
  }
}

const TOKEN_KEY = 'leavora.token'
export const tokenStore = {
  get: () => sessionStorage.getItem(TOKEN_KEY),
  set: (token: string) => sessionStorage.setItem(TOKEN_KEY, token),
  clear: () => sessionStorage.removeItem(TOKEN_KEY),
}

let onExpired = () => {}
export const onSessionExpired = (handler: () => void) => {
  onExpired = handler
}

const MESSAGES: Record<number, string> = {
  400: 'Les informations saisies ne sont pas valides.',
  401: 'Identifiants invalides.',
  403: 'Vous n’avez pas accès à cette action.',
  404: 'Élément introuvable.',
  409: 'Action impossible : la demande a changé ou chevauche une autre.',
  422: 'La demande ne respecte pas les règles de congé (solde, politique ou dates).',
}

const call = async <T>(path: string, body?: unknown, method = body === undefined ? 'GET' : 'POST'): Promise<T> => {
  const token = tokenStore.get()
  const headers: Record<string, string> = {}
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  if (token) headers.Authorization = `Bearer ${token}`

  let response: Response
  try {
    response = await fetch(`/api/v1${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  } catch {
    throw new ApiError(0, 'Serveur injoignable.')
  }
  if (!response.ok) {
    if (response.status === 401 && token) onExpired()
    const detail = await response.json().then((e) => e?.message as string | undefined, () => undefined)
    throw new ApiError(response.status, detail || (MESSAGES[response.status] ?? 'Le serveur ne répond pas. Réessayez.'))
  }
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export const api = {
  login: (email: string, password: string) => call<{ accessToken: string }>('/auth/login', { email, password }),
  leaveTypes: () => call<LeaveType[]>('/leave-types'),
  balances: () => call<Balance[]>('/leave-balances/me'),
  requests: () => call<LeaveRequest[]>('/leave-requests'),
  request: (id: string) => call<LeaveRequest>(`/leave-requests/${encodeURIComponent(id)}`),
  preview: (period: Period) => call<{ days: number }>('/leave-requests/preview', period),
  submit: (period: Period & { reason: string }) => call<LeaveRequest>('/leave-requests', period),
  cancel: (id: string) => call<void>(`/leave-requests/${encodeURIComponent(id)}/cancel`, undefined, 'POST'),
  approvals: () => call<Approval[]>('/approvals'),
  decide: (id: string, decision: 'approve' | 'reject', comment?: string) =>
    call<void>(`/approvals/${encodeURIComponent(id)}/${decision}`, { comment: comment ?? null }),
  notifications: () => call<Notification[]>('/notifications'),
  employees: (page: number) => call<EmployeePage>(`/employees?page=${page}&size=20`),
}
