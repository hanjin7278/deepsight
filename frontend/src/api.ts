import type {
  ApiResult,
  CreatedUserCredentialVO,
  KbChunkHitVO,
  KbDocumentVO,
  KbSearchCompareVO,
  LoginLogVO,
  QuotaStatusVO,
  RagEvalReportVO,
  ResearchMessageVO,
  ResearchPlan,
  SessionDetailVO,
  SessionSummaryVO,
  UserAdminVO,
  UserVO,
} from './types';

export class ApiError extends Error {
  code: number;
  status: number;

  constructor(message: string, code: number, status: number) {
    super(message);
    this.code = code;
    this.status = status;
  }
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    credentials: 'include',
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers ?? {}),
    },
    ...init,
  });

  if (res.status === 401) {
    window.dispatchEvent(new CustomEvent('deepsight:unauthorized'));
  }

  let body: ApiResult<T> | null = null;
  try {
    body = (await res.json()) as ApiResult<T>;
  } catch {
    throw new ApiError(`网络请求异常 (HTTP ${res.status})`, res.status, res.status);
  }

  if (!res.ok || body.code !== 0) {
    throw new ApiError(body.message || '请求执行失败', body.code, res.status);
  }
  return body.data;
}

export const api = {
  login: (username: string, password: string) =>
    request<UserVO>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username, password }),
    }),

  logout: () => request<void>('/api/auth/logout', { method: 'POST' }),

  me: () => request<UserVO>('/api/auth/me'),

  myQuota: () => request<QuotaStatusVO>('/api/quota/me'),

  listSessions: () => request<SessionSummaryVO[]>('/api/sessions'),

  createSession: (topic: string, searchModes: string[]) =>
    request<SessionSummaryVO>('/api/sessions', {
      method: 'POST',
      body: JSON.stringify({ topic, searchModes }),
    }),

  getSessionDetail: (sessionNo: string) =>
    request<SessionDetailVO>(`/api/sessions/${encodeURIComponent(sessionNo)}`),

  approvePlan: (sessionNo: string, plan: ResearchPlan) =>
    request<SessionSummaryVO>(`/api/sessions/${encodeURIComponent(sessionNo)}/plan/approve`, {
      method: 'POST',
      body: JSON.stringify({ plan }),
    }),

  askFollowUp: (sessionNo: string, question: string) =>
    request<ResearchMessageVO>(`/api/sessions/${encodeURIComponent(sessionNo)}/chat`, {
      method: 'POST',
      body: JSON.stringify({ question }),
    }),

  listKbDocuments: () => request<KbDocumentVO[]>('/api/kb/documents'),

  listKbChunks: (docCode: string) =>
    request<KbChunkHitVO[]>(`/api/kb/documents/${encodeURIComponent(docCode)}/chunks`),

  compareKbSearch: (query: string, category: string, topK = 4) =>
    request<KbSearchCompareVO>('/api/kb/search', {
      method: 'POST',
      body: JSON.stringify({ query, category: category || null, topK }),
    }),

  uploadKbDocument: (payload: {
    docCode: string;
    title: string;
    category: string;
    contentMd: string;
  }) =>
    request<KbDocumentVO>('/api/admin/kb/documents', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  evaluateRagBenchmark: (topK = 4) =>
    request<RagEvalReportVO>(`/api/admin/kb/evaluate?topK=${topK}`, {
      method: 'POST',
    }),

  listUsers: () => request<UserAdminVO[]>('/api/admin/users'),

  createUser: (payload: {
    username: string;
    nickname?: string;
    dailySessionLimit?: number | null;
    dailyChatLimit?: number | null;
    dailyModelCallLimit?: number | null;
    remark?: string;
  }) =>
    request<CreatedUserCredentialVO>('/api/admin/users', {
      method: 'POST',
      body: JSON.stringify(payload),
    }),

  updateUser: (
    id: number,
    payload: {
      nickname?: string;
      status?: 'ENABLED' | 'DISABLED';
      dailySessionLimit?: number | null;
      dailyChatLimit?: number | null;
      dailyModelCallLimit?: number | null;
      remark?: string;
    }
  ) =>
    request<UserAdminVO>(`/api/admin/users/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload),
    }),

  resetUserPassword: (id: number) =>
    request<CreatedUserCredentialVO>(`/api/admin/users/${id}/reset-password`, {
      method: 'POST',
    }),

  listLoginLogs: () => request<LoginLogVO[]>('/api/admin/login-logs'),
};
