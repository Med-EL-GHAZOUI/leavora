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

export type Absence = { employee: string; type: string; startDate: string; endDate: string; days: number; status: Status }
export type Total = { name: string; days: number }
export type DashboardData = {
  scope: 'COMPANY' | 'TEAM'
  year: number
  headcount: number
  pendingRequests: number
  approvedDays: number
  absentToday: Absence[]
  upcoming: Absence[]
  byDepartment: Total[]
  byType: Total[]
  byMonth: { month: number; days: number }[]
}
export type LeaveTypeConfig = LeaveType & { deductsBalance: boolean; requiresAttachment: boolean; active: boolean }
export type Policy = {
  id: string
  leaveTypeId: string
  name: string
  version: number
  daysPerMonth: number
  maxCarryOver: number
  countingMode: 'WORKING' | 'CALENDAR'
  validFrom: string
}
export type Holiday = { id: string; date: string; label: string }
export type Department = { id: string; name: string; headEmployeeId: string | null; minPresent: number; active: boolean }
export type WorkflowStep = {
  position?: number
  approverKind: 'DIRECT_MANAGER' | 'UPPER_MANAGER' | 'HR' | 'USER'
  approverUserId: string | null
  delegable: boolean
  slaDays: number | null
  minDays: number
  refusalCommentRequired: boolean
}
export type Workflow = { id: string; name: string; version: number; steps: WorkflowStep[] }
export type User = { id: string; email: string; active: boolean; employeeId: string | null }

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
  // les routes /auth sont publiques, et un jeton expiré les ferait répondre 401
  if (token && !path.startsWith('/auth/')) headers.Authorization = `Bearer ${token}`

  let response: Response
  try {
    response = await fetch(`/api/v1${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  } catch {
    throw new ApiError(0, 'Serveur injoignable.')
  }
  if (!response.ok) {
    if (response.status === 401 && token) onExpired()
    const detail = await response.json().then((e) => (e?.detail ?? e?.message) as string | undefined, () => undefined)
    throw new ApiError(response.status, detail || (MESSAGES[response.status] ?? 'Le serveur ne répond pas. Réessayez.'))
  }
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}

export const api = {
  login: (email: string, password: string) => call<{ accessToken: string }>('/auth/login', { email, password }),
  forgotPassword: (email: string) => call<void>('/auth/password/forgot', { email }),
  resetPassword: (token: string, password: string) => call<void>('/auth/password/reset', { token, password }),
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
  dashboard: (year: number) => call<DashboardData>(`/dashboard?year=${year}`),
  users: () => call<User[]>('/users'),
  workflow: () => call<Workflow>('/workflows/active'),
  saveWorkflow: (name: string, steps: WorkflowStep[]) => call<Workflow>('/workflows', { name, steps }),
  typeSettings: () => call<LeaveTypeConfig[]>('/settings/leave-types'),
  createType: (type: Omit<LeaveTypeConfig, 'id' | 'active'>) => call<LeaveTypeConfig>('/leave-types', type),
  updateType: (id: string, type: { name: string; requiresAttachment: boolean; active: boolean }) =>
    call<LeaveTypeConfig>(`/leave-types/${encodeURIComponent(id)}`, type, 'PUT'),
  policies: () => call<Policy[]>('/leave-policies'),
  createPolicy: (policy: Omit<Policy, 'id' | 'version'>) => call<Policy>('/leave-policies', policy),
  holidays: (year: number) => call<Holiday[]>(`/holidays?year=${year}`),
  createHoliday: (holiday: Omit<Holiday, 'id'>) => call<Holiday>('/holidays', holiday),
  deleteHoliday: (id: string) => call<void>(`/holidays/${encodeURIComponent(id)}`, undefined, 'DELETE'),
  departments: () => call<Department[]>('/departments'),
  createDepartment: (department: Omit<Department, 'id' | 'active'>) => call<Department>('/departments', department),
  updateDepartment: (id: string, department: Omit<Department, 'id' | 'active'>) =>
    call<Department>(`/departments/${encodeURIComponent(id)}`, department, 'PUT'),
  deactivateDepartment: (id: string) => call<void>(`/departments/${encodeURIComponent(id)}`, undefined, 'DELETE'),
}
