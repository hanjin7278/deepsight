export interface ApiResult<T> {
  code: number;
  message: string;
  data: T;
}

export interface UserVO {
  id: number;
  username: string;
  nickname: string;
  role: 'ADMIN' | 'GUEST';
  expireAt?: string | null;
}

export interface QuotaStatusVO {
  quotaEnabled: boolean;
  effectiveRemainingSessions: number;
  effectiveRemainingChats: number;
  userUsedSessions: number;
  userSessionLimit: number;
  ipUsedSessions: number;
  ipSessionLimit: number;
  userUsedModelCalls: number;
  userModelCallLimit: number;
  ipUsedModelCalls: number;
  ipModelCallLimit: number;
}

export interface SubQuestionItem {
  index: number;
  question: string;
  searchHint: 'KB' | 'WEB' | string;
  enabled: boolean;
}

export interface ResearchPlan {
  objective: string;
  subQuestions: SubQuestionItem[];
}

export type SessionStatus =
  | 'PLANNING'
  | 'WAITING_APPROVAL'
  | 'RESEARCHING'
  | 'WRITING'
  | 'COMPLETED'
  | 'FAILED';

export interface SessionSummaryVO {
  sessionNo: string;
  topic: string;
  searchModes: string[];
  status: SessionStatus;
  preset: boolean;
  modelCallCount: number;
  totalTokens: number;
  durationMs: number;
  createdAt: string;
}

export interface CitationVO {
  citeIndex: number;
  sourceType: 'KB' | 'WEB';
  title: string;
  urlOrDoc: string;
  section?: string | null;
  snippet: string;
  score?: number | null;
}

export interface TraceEventVO {
  seqNo: number;
  nodeName: string;
  eventType: string;
  payload: Record<string, unknown>;
  tokens: number;
  durationMs: number;
  createdAt: string;
}

export interface ResearchMessageVO {
  id: number;
  role: 'USER' | 'ASSISTANT';
  content: string;
  citations: number[];
  tokens: number;
  createdAt: string;
}

export interface SessionDetailVO {
  sessionNo: string;
  topic: string;
  searchModes: string[];
  plan: ResearchPlan | null;
  status: SessionStatus;
  preset: boolean;
  reflectionCount: number;
  reportMd: string | null;
  errorMessage?: string | null;
  modelCallCount: number;
  totalTokens: number;
  durationMs: number;
  createdAt: string;
  citations: CitationVO[];
  traceEvents: TraceEventVO[];
  messages: ResearchMessageVO[];
}

export interface KbDocumentVO {
  id: number;
  docCode: string;
  title: string;
  category: string;
  chunkCount: number;
  status: string;
  indexedAt: string;
}

export interface KbChunkHitVO {
  chunkId: string;
  docCode: string;
  title: string;
  category: string;
  breadcrumb: string;
  content: string;
  score: number;
  matchChannel: 'VECTOR' | 'KEYWORD' | 'BOTH' | 'STORED';
}

export interface KbSearchCompareVO {
  query: string;
  vectorHits: KbChunkHitVO[];
  vectorLatencyMs: number;
  hybridHits: KbChunkHitVO[];
  hybridLatencyMs: number;
}

export interface RagEvalReportVO {
  totalCases: number;
  topK: number;
  vectorHitRate: number;
  vectorMrr: number;
  hybridHitRate: number;
  hybridMrr: number;
  identifierVectorHitRate: number;
  identifierHybridHitRate: number;
  caseHighlights: string[];
}

export interface UserAdminVO {
  id: number;
  username: string;
  nickname: string;
  role: 'ADMIN' | 'GUEST';
  status: 'ENABLED' | 'DISABLED';
  expireAt?: string | null;
  dailySessionLimit?: number | null;
  dailyChatLimit?: number | null;
  dailyModelCallLimit?: number | null;
  todayUsedSessions: number;
  todayUsedModelCalls: number;
  passwordUpdatedAt?: string | null;
  lastLoginAt?: string | null;
  lastLoginIp?: string | null;
  remark?: string | null;
  createdAt: string;
}

export interface CreatedUserCredentialVO {
  userId: number;
  username: string;
  rawPassword: string;
}

export interface LoginLogVO {
  id: number;
  userId?: number | null;
  username: string;
  clientIp: string;
  userAgent?: string | null;
  success: boolean;
  failReason?: string | null;
  createdAt: string;
}
