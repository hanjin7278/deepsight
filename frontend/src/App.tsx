import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  BookOpen,
  Compass,
  FlaskConical,
  Globe,
  Loader2,
  LogOut,
  MessageSquarePlus,
  Plus,
  Send,
  Shield,
  Sparkles,
  Zap,
} from 'lucide-react';
import { api } from './api';
import { AdminPanel } from './components/AdminPanel';
import { CitationReportRenderer } from './components/CitationReportRenderer';
import { KnowledgeLab } from './components/KnowledgeLab';
import { LoginPage } from './components/LoginPage';
import { PlanReviewCard } from './components/PlanReviewCard';
import { TopologyInspector } from './components/TopologyInspector';
import type {
  CitationVO,
  QuotaStatusVO,
  ResearchPlan,
  SessionDetailVO,
  SessionStatus,
  SessionSummaryVO,
  TraceEventVO,
  UserVO,
} from './types';

const STARTER_TOPICS = [
  '对比 Spring AI Alibaba StateGraph 与 LangGraph 在企业级 Java 多智能体落地中的优劣势与检查点设计',
  '在不引入 Elasticsearch 的前提下，如何基于单实例 PostgreSQL 实现高召回率混合检索与防刷治理？',
  'MCP（Model Context Protocol）协议接入外部工具时的安全边界、SSRF 防护与提示词注入隔离方案',
];

export const App: React.FC = () => {
  const [currentUser, setCurrentUser] = useState<UserVO | null>(null);
  const [booting, setBooting] = useState(true);
  const [activeNav, setActiveNav] = useState<'workbench' | 'rag_lab' | 'admin'>('workbench');

  const [quota, setQuota] = useState<QuotaStatusVO | null>(null);
  const [sessions, setSessions] = useState<SessionSummaryVO[]>([]);
  const [activeSessionNo, setActiveSessionNo] = useState<string | null>(null);
  const [sessionDetail, setSessionDetail] = useState<SessionDetailVO | null>(null);

  // Composer states
  const [topicInput, setTopicInput] = useState('');
  const [modeKb, setModeKb] = useState(true);
  const [modeWeb, setModeWeb] = useState(true);
  const [creating, setCreating] = useState(false);
  const [approving, setApproving] = useState(false);
  const [errorBanner, setErrorBanner] = useState<string | null>(null);

  // Follow-up chat states
  const [followUpInput, setFollowUpInput] = useState('');
  const [askingChat, setAskingChat] = useState(false);

  // Right inspector states
  const [inspectorTab, setInspectorTab] = useState<'topology' | 'citations'>('topology');
  const [highlightedCite, setHighlightedCite] = useState<number | null>(null);

  const eventSourceRef = useRef<EventSource | null>(null);

  const closeStream = useCallback(() => {
    if (eventSourceRef.current) {
      eventSourceRef.current.close();
      eventSourceRef.current = null;
    }
  }, []);

  const refreshSidebarAndQuota = useCallback(async () => {
    const [q, sList] = await Promise.all([api.myQuota(), api.listSessions()]);
    setQuota(q);
    setSessions(sList);
    return sList;
  }, []);

  useEffect(() => {
    const onUnauth = () => {
      closeStream();
      setCurrentUser(null);
    };
    window.addEventListener('deepsight:unauthorized', onUnauth);
    api
      .me()
      .then(async (u) => {
        setCurrentUser(u);
        const list = await refreshSidebarAndQuota();
        if (list.length > 0) {
          setActiveSessionNo(list[0].sessionNo);
        }
      })
      .catch(() => {
        setCurrentUser(null);
      })
      .finally(() => setBooting(false));

    return () => {
      window.removeEventListener('deepsight:unauthorized', onUnauth);
      closeStream();
    };
  }, [closeStream, refreshSidebarAndQuota]);

  const openSessionStream = useCallback(
    (sessionNo: string) => {
      closeStream();
      const es = new EventSource(`/api/sessions/${encodeURIComponent(sessionNo)}/stream`, {
        withCredentials: true,
      });
      eventSourceRef.current = es;

      es.addEventListener('node_event', (e: MessageEvent) => {
        const ev = JSON.parse(e.data) as TraceEventVO;
        setSessionDetail((prev) => {
          if (!prev || prev.sessionNo !== sessionNo) return prev;
          if (prev.traceEvents.some((x) => x.seqNo === ev.seqNo)) return prev;
          const nextReflection =
            ev.eventType === 'CRITIQUE_RETRY' ? prev.reflectionCount + 1 : prev.reflectionCount;
          return {
            ...prev,
            reflectionCount: nextReflection,
            traceEvents: [...prev.traceEvents, ev].sort((a, b) => a.seqNo - b.seqNo),
          };
        });
      });

      es.addEventListener('plan_ready', (e: MessageEvent) => {
        const plan = JSON.parse(e.data) as ResearchPlan;
        setSessionDetail((prev) => (prev && prev.sessionNo === sessionNo ? { ...prev, plan } : prev));
      });

      es.addEventListener('citation_added', (e: MessageEvent) => {
        const cite = JSON.parse(e.data) as CitationVO;
        setSessionDetail((prev) => {
          if (!prev || prev.sessionNo !== sessionNo) return prev;
          if (prev.citations.some((c) => c.citeIndex === cite.citeIndex)) return prev;
          return {
            ...prev,
            citations: [...prev.citations, cite].sort((a, b) => a.citeIndex - b.citeIndex),
          };
        });
      });

      es.addEventListener('report_delta', (e: MessageEvent) => {
        const payload = JSON.parse(e.data) as { delta: string };
        setSessionDetail((prev) =>
          prev && prev.sessionNo === sessionNo
            ? { ...prev, reportMd: (prev.reportMd ?? '') + payload.delta }
            : prev
        );
      });

      es.addEventListener('report_snapshot', (e: MessageEvent) => {
        const payload = JSON.parse(e.data) as { reportMd: string };
        setSessionDetail((prev) =>
          prev && prev.sessionNo === sessionNo ? { ...prev, reportMd: payload.reportMd } : prev
        );
      });

      es.addEventListener('session_status', (e: MessageEvent) => {
        const payload = JSON.parse(e.data) as {
          sessionNo: string;
          status: SessionStatus;
          message?: string;
        };
        setSessionDetail((prev) =>
          prev && prev.sessionNo === sessionNo
            ? {
                ...prev,
                status: payload.status,
                errorMessage: payload.status === 'FAILED' ? payload.message : prev.errorMessage,
              }
            : prev
        );
        if (payload.status === 'COMPLETED' || payload.status === 'FAILED') {
          es.close();
          if (eventSourceRef.current === es) {
            eventSourceRef.current = null;
          }
          void api.getSessionDetail(sessionNo).then((fresh) => {
            setSessionDetail(fresh);
            void refreshSidebarAndQuota();
          });
        }
      });

      es.onerror = () => {
        es.close();
      };
    },
    [closeStream, refreshSidebarAndQuota]
  );

  // Load selected session detail
  useEffect(() => {
    if (!currentUser || !activeSessionNo) {
      closeStream();
      setSessionDetail(null);
      return;
    }
    setErrorBanner(null);
    setHighlightedCite(null);
    api
      .getSessionDetail(activeSessionNo)
      .then((detail) => {
        setSessionDetail(detail);
        if (detail.status !== 'COMPLETED' && detail.status !== 'FAILED') {
          openSessionStream(activeSessionNo);
        } else {
          closeStream();
        }
      })
      .catch((err) => {
        setErrorBanner(err instanceof Error ? err.message : '读取会话详情失败');
      });
  }, [activeSessionNo, closeStream, currentUser, openSessionStream]);

  const handleLoginSuccess = async (user: UserVO) => {
    setCurrentUser(user);
    const list = await refreshSidebarAndQuota();
    if (list.length > 0) {
      setActiveSessionNo(list[0].sessionNo);
    }
  };

  const handleLogout = async () => {
    closeStream();
    try {
      await api.logout();
    } finally {
      setCurrentUser(null);
      setSessionDetail(null);
      setActiveSessionNo(null);
    }
  };

  const handleStartNewSession = async (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = topicInput.trim();
    if (trimmed.length < 4) {
      setErrorBanner('请输入至少 4 个字的调研课题');
      return;
    }
    const modes: string[] = [];
    if (modeKb) modes.push('KB');
    if (modeWeb) modes.push('WEB');
    if (modes.length === 0) {
      setErrorBanner('请至少启用一种检索通道（私域知识库或全网搜索）');
      return;
    }

    setCreating(true);
    setErrorBanner(null);
    try {
      const created = await api.createSession(trimmed, modes);
      setTopicInput('');
      setInspectorTab('topology');
      await refreshSidebarAndQuota();
      setActiveSessionNo(created.sessionNo);
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '发起调研失败');
    } finally {
      setCreating(false);
    }
  };

  const handleApprovePlan = async (plan: ResearchPlan) => {
    if (!sessionDetail) return;
    setApproving(true);
    setErrorBanner(null);
    try {
      await api.approvePlan(sessionDetail.sessionNo, plan);
      setSessionDetail((prev) =>
        prev ? { ...prev, plan, status: 'RESEARCHING' } : prev
      );
      openSessionStream(sessionDetail.sessionNo);
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '确认大纲失败');
    } finally {
      setApproving(false);
    }
  };

  const handleSendFollowUp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!sessionDetail || !followUpInput.trim()) return;
    const q = followUpInput.trim();
    setAskingChat(true);
    setErrorBanner(null);
    try {
      setFollowUpInput('');
      await api.askFollowUp(sessionDetail.sessionNo, q);
      const updated = await api.getSessionDetail(sessionDetail.sessionNo);
      setSessionDetail(updated);
      await refreshSidebarAndQuota();
    } catch (err) {
      setErrorBanner(err instanceof Error ? err.message : '追问请求失败');
    } finally {
      setAskingChat(false);
    }
  };

  const handleCitationClick = (citeIndex: number) => {
    setInspectorTab('citations');
    setHighlightedCite(citeIndex);
  };

  if (booting) {
    return (
      <div className="abyss-backdrop min-h-screen flex items-center justify-center text-slate-400 text-sm gap-2">
        <Loader2 className="w-4 h-4 animate-spin text-sky-400" />
        <span>正在加载 DeepSight 工作台...</span>
      </div>
    );
  }

  if (!currentUser) {
    return <LoginPage onLoginSuccess={(u) => void handleLoginSuccess(u)} />;
  }

  const presetSessions = sessions.filter((s) => s.preset);
  const mySessions = sessions.filter((s) => !s.preset);

  return (
    <div className="abyss-backdrop min-h-screen lg:h-screen flex flex-col overflow-hidden">
      {/* Top Optical Glass Bar */}
      <header className="liquid-glass z-20 px-4 py-2.5 flex flex-wrap items-center justify-between gap-3 border-x-0 border-t-0">
        <div className="flex items-center gap-5">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-xl bg-sky-500/20 border border-sky-400/40 flex items-center justify-center text-sky-300">
              <Compass className="w-4 h-4" aria-hidden="true" />
            </div>
            <div>
              <span className="font-semibold text-sm text-slate-50 tracking-tight">
                DeepSight 深见
              </span>
              <span className="hidden sm:inline-block ml-2 text-[11px] text-slate-400">
                多智能体工作台
              </span>
            </div>
          </div>

          <nav aria-label="主导航" className="flex items-center gap-1 bg-slate-950/55 p-1 rounded-xl border border-slate-800">
            <button
              type="button"
              onClick={() => setActiveNav('workbench')}
              className={`px-3 py-1.5 rounded-lg text-xs font-medium flex items-center gap-1.5 cursor-pointer transition ${
                activeNav === 'workbench'
                  ? 'bg-sky-500/22 text-sky-200 border border-sky-400/35'
                  : 'text-slate-400 hover:text-slate-200'
              }`}
            >
              <Sparkles className="w-3.5 h-3.5" aria-hidden="true" />
              <span>深度调研</span>
            </button>

            <button
              type="button"
              onClick={() => setActiveNav('rag_lab')}
              className={`px-3 py-1.5 rounded-lg text-xs font-medium flex items-center gap-1.5 cursor-pointer transition ${
                activeNav === 'rag_lab'
                  ? 'bg-sky-500/22 text-sky-200 border border-sky-400/35'
                  : 'text-slate-400 hover:text-slate-200'
              }`}
            >
              <FlaskConical className="w-3.5 h-3.5" aria-hidden="true" />
              <span>RAG 混合检索实验室</span>
            </button>

            {currentUser.role === 'ADMIN' && (
              <button
                type="button"
                onClick={() => setActiveNav('admin')}
                className={`px-3 py-1.5 rounded-lg text-xs font-medium flex items-center gap-1.5 cursor-pointer transition ${
                  activeNav === 'admin'
                    ? 'bg-sky-500/22 text-sky-200 border border-sky-400/35'
                    : 'text-slate-400 hover:text-slate-200'
                }`}
              >
                <Shield className="w-3.5 h-3.5" aria-hidden="true" />
                <span>账号与安全审计</span>
              </button>
            )}
          </nav>
        </div>

        {/* Right Quota Capsule & User */}
        <div className="flex items-center gap-3">
          {quota && (
            <div className="hidden md:flex items-center gap-2 px-3 py-1 rounded-full bg-slate-950/65 border border-slate-800 text-xs text-slate-300">
              <Zap className="w-3.5 h-3.5 text-sky-400" aria-hidden="true" />
              {quota.quotaEnabled ? (
                <span className="font-mono-metric">
                  今日剩余调研 <strong className="text-sky-300">{quota.effectiveRemainingSessions}</strong> 次 ·
                  追问 <strong className="text-sky-300">{quota.effectiveRemainingChats}</strong> 次
                </span>
              ) : (
                <span>管理员免限额模式</span>
              )}
            </div>
          )}

          <div className="flex items-center gap-2 text-xs text-slate-300">
            <span className="px-2 py-0.5 rounded bg-slate-800 text-slate-200">
              {currentUser.nickname || currentUser.username}
            </span>
            <button
              type="button"
              onClick={() => void handleLogout()}
              aria-label="退出登录"
              title="退出登录"
              className="p-1.5 rounded-lg text-slate-400 hover:text-rose-300 hover:bg-slate-800/70 cursor-pointer transition"
            >
              <LogOut className="w-4 h-4" />
            </button>
          </div>
        </div>
      </header>

      {/* Main Content Router */}
      {activeNav === 'rag_lab' ? (
        <KnowledgeLab isAdmin={currentUser.role === 'ADMIN'} />
      ) : activeNav === 'admin' && currentUser.role === 'ADMIN' ? (
        <AdminPanel />
      ) : (
        /* 3-Column Deep Research Workbench */
        <div className="flex-1 flex flex-col lg:flex-row min-h-0 overflow-hidden">
          {/* Left Session Rail */}
          <aside className="w-full lg:w-[272px] shrink-0 border-b lg:border-b-0 lg:border-r border-slate-800/80 bg-slate-950/45 flex flex-col max-h-60 lg:max-h-none">
            <div className="p-3">
              <button
                type="button"
                onClick={() => {
                  setActiveSessionNo(null);
                  setSessionDetail(null);
                  setErrorBanner(null);
                }}
                className="w-full py-2 px-3 rounded-xl liquid-pill-btn text-xs font-medium text-sky-50 flex items-center justify-center gap-1.5 cursor-pointer"
              >
                <Plus className="w-4 h-4 text-sky-300" aria-hidden="true" />
                <span>发起新课题调研</span>
              </button>
            </div>

            <div className="flex-1 overflow-y-auto px-2.5 pb-4 space-y-4">
              {presetSessions.length > 0 && (
                <div className="space-y-1">
                  <div className="px-2 text-[11px] font-medium text-slate-400">
                    精选架构案例（免额度秒开）
                  </div>
                  {presetSessions.map((s) => (
                    <button
                      key={s.sessionNo}
                      type="button"
                      onClick={() => setActiveSessionNo(s.sessionNo)}
                      className={`w-full text-left px-2.5 py-2 rounded-xl text-xs transition cursor-pointer ${
                        activeSessionNo === s.sessionNo
                          ? 'bg-sky-500/18 text-sky-100 border border-sky-400/35'
                          : 'text-slate-300 hover:bg-slate-900/70 border border-transparent'
                      }`}
                    >
                      <div className="line-clamp-2 leading-snug font-medium">{s.topic}</div>
                      <div className="text-[10px] text-emerald-400/90 mt-1 font-mono-metric">
                        预置完整轨迹 · {s.totalTokens} tokens
                      </div>
                    </button>
                  ))}
                </div>
              )}

              <div className="space-y-1">
                <div className="px-2 text-[11px] font-medium text-slate-400">
                  我的实时调研 ({mySessions.length})
                </div>
                {mySessions.length === 0 ? (
                  <div className="px-2 py-3 text-[11px] text-slate-500">
                    点击上方按钮输入任意技术课题，体验实时图编排调研。
                  </div>
                ) : (
                  mySessions.map((s) => (
                    <button
                      key={s.sessionNo}
                      type="button"
                      onClick={() => setActiveSessionNo(s.sessionNo)}
                      className={`w-full text-left px-2.5 py-2 rounded-xl text-xs transition cursor-pointer ${
                        activeSessionNo === s.sessionNo
                          ? 'bg-sky-500/18 text-sky-100 border border-sky-400/35'
                          : 'text-slate-300 hover:bg-slate-900/70 border border-transparent'
                      }`}
                    >
                      <div className="line-clamp-2 leading-snug">{s.topic}</div>
                      <div className="text-[10px] text-slate-500 mt-1 font-mono-metric">
                        {s.status} · {s.modelCallCount} calls
                      </div>
                    </button>
                  ))
                )}
              </div>
            </div>
          </aside>

          {/* Center Research Stage */}
          <main className="flex-1 overflow-y-auto px-4 sm:px-8 py-6 min-w-0">
            <div className="max-w-[800px] mx-auto space-y-6 pb-12">
              {errorBanner && (
                <div
                  role="alert"
                  className="rounded-2xl bg-rose-950/65 border border-rose-500/40 px-4 py-3 text-xs text-rose-200"
                >
                  {errorBanner}
                </div>
              )}

              {!sessionDetail ? (
                /* New Research Optical Command Composer */
                <div className="pt-6 sm:pt-12 space-y-8">
                  <div className="space-y-2.5">
                    <h1 className="text-2xl sm:text-3xl font-semibold text-slate-50 tracking-tight">
                      透明可控的多智能体深度技术调研
                    </h1>
                    <p className="text-sm text-slate-400 leading-relaxed">
                      Planner 自动拆解子课题并持久化中断等待确认，随后并发调度私域知识库研究员与全网情报研究员，经 Critic 审校后流式生成带精确角标溯源的深度报告。
                    </p>
                  </div>

                  <form
                    onSubmit={handleStartNewSession}
                    className="liquid-glass rounded-3xl p-5 space-y-4"
                  >
                    <label htmlFor="topic-composer" className="sr-only">
                      输入深度调研课题
                    </label>
                    <textarea
                      id="topic-composer"
                      rows={3}
                      value={topicInput}
                      onChange={(e) => setTopicInput(e.target.value)}
                      placeholder="输入你想深度调研的 AI 架构、分布式工程或技术选型课题..."
                      className="w-full bg-transparent text-sm sm:text-base text-slate-100 placeholder:text-slate-500 resize-none focus:outline-none leading-relaxed"
                    />

                    <div className="flex flex-wrap items-center justify-between gap-3 pt-3 border-t border-slate-800/80">
                      <div className="flex items-center gap-2">
                        <button
                          type="button"
                          onClick={() => setModeKb((v) => !v)}
                          className={`px-3 py-1.5 rounded-xl text-xs font-medium flex items-center gap-1.5 border cursor-pointer transition ${
                            modeKb
                              ? 'bg-emerald-500/18 text-emerald-200 border-emerald-400/45'
                              : 'bg-slate-900/60 text-slate-500 border-slate-800'
                          }`}
                        >
                          <BookOpen className="w-3.5 h-3.5" />
                          <span>私域知识库 (RRF 混合)</span>
                        </button>

                        <button
                          type="button"
                          onClick={() => setModeWeb((v) => !v)}
                          className={`px-3 py-1.5 rounded-xl text-xs font-medium flex items-center gap-1.5 border cursor-pointer transition ${
                            modeWeb
                              ? 'bg-blue-500/18 text-blue-200 border-blue-400/45'
                              : 'bg-slate-900/60 text-slate-500 border-slate-800'
                          }`}
                        >
                          <Globe className="w-3.5 h-3.5" />
                          <span>全网实时搜索</span>
                        </button>
                      </div>

                      <button
                        type="submit"
                        disabled={creating}
                        className="px-5 py-2 rounded-xl liquid-pill-btn text-sm font-medium text-sky-50 flex items-center gap-2 cursor-pointer disabled:opacity-50"
                      >
                        {creating ? (
                          <Loader2 className="w-4 h-4 animate-spin" />
                        ) : (
                          <Send className="w-4 h-4 text-sky-300" />
                        )}
                        <span>{creating ? '正在启动规划...' : '启动深度调研'}</span>
                      </button>
                    </div>
                  </form>

                  <div className="space-y-2.5">
                    <div className="text-xs font-medium text-slate-400">推荐一键填入课题</div>
                    <div className="grid grid-cols-1 gap-2">
                      {STARTER_TOPICS.map((t) => (
                        <button
                          key={t}
                          type="button"
                          onClick={() => setTopicInput(t)}
                          className="text-left p-3.5 rounded-2xl bg-slate-900/55 hover:bg-slate-900/85 border border-slate-800/90 hover:border-sky-400/35 text-xs text-slate-300 leading-relaxed cursor-pointer transition"
                        >
                          {t}
                        </button>
                      ))}
                    </div>
                  </div>
                </div>
              ) : (
                /* Active / Completed Session View */
                <div className="space-y-6">
                  {/* Session Header */}
                  <div className="space-y-2">
                    <div className="flex flex-wrap items-center gap-2 text-xs">
                      <span
                        className={`px-2.5 py-0.5 rounded-full font-mono-metric font-medium ${
                          sessionDetail.status === 'COMPLETED'
                            ? 'bg-emerald-500/15 text-emerald-300 border border-emerald-500/30'
                            : sessionDetail.status === 'WAITING_APPROVAL'
                            ? 'bg-amber-500/15 text-amber-300 border border-amber-500/30'
                            : sessionDetail.status === 'FAILED'
                            ? 'bg-rose-500/15 text-rose-300 border border-rose-500/30'
                            : 'bg-sky-500/15 text-sky-300 border border-sky-500/30'
                        }`}
                      >
                        {sessionDetail.status}
                      </span>
                      {sessionDetail.preset && (
                        <span className="px-2 py-0.5 rounded-full bg-indigo-500/15 text-indigo-300 border border-indigo-500/30">
                          系统精选案例回放
                        </span>
                      )}
                      <span className="text-slate-400 font-mono-metric">
                        模型调用 {sessionDetail.modelCallCount} 次 · {sessionDetail.totalTokens} tokens · 耗时{' '}
                        {(sessionDetail.durationMs / 1000).toFixed(1)}s
                      </span>
                    </div>

                    <h1 className="text-xl sm:text-2xl font-semibold text-slate-50 leading-snug">
                      {sessionDetail.topic}
                    </h1>
                  </div>

                  {/* Planning Loader */}
                  {sessionDetail.status === 'PLANNING' && (
                    <div className="liquid-glass rounded-2xl p-6 flex items-center gap-3 text-sm text-sky-200">
                      <Loader2 className="w-5 h-5 animate-spin text-sky-400 shrink-0" />
                      <span>Planner 规划智能体正在拆解研究大纲并分配私域/全网检索通道...</span>
                    </div>
                  )}

                  {/* HITL Plan Review Card */}
                  {sessionDetail.status === 'WAITING_APPROVAL' && sessionDetail.plan && (
                    <PlanReviewCard
                      initialPlan={sessionDetail.plan}
                      allowedModes={sessionDetail.searchModes}
                      submitting={approving}
                      onApprove={(p) => void handleApprovePlan(p)}
                    />
                  )}

                  {/* Researching Progress Banner */}
                  {sessionDetail.status === 'RESEARCHING' && (
                    <div className="liquid-glass rounded-2xl p-5 flex items-center justify-between gap-4 text-sm text-sky-200">
                      <div className="flex items-center gap-3">
                        <Loader2 className="w-5 h-5 animate-spin text-sky-400 shrink-0" />
                        <span>
                          双路研究员智能体正在并发检索私域知识库与外部网页，并由 Critic 审校完备度（右侧可实时观察工具调用与证据入池）...
                        </span>
                      </div>
                      <span className="font-mono-metric text-xs text-sky-300 shrink-0">
                        已入池 [{sessionDetail.citations.length}] 条
                      </span>
                    </div>
                  )}

                  {/* Failed State */}
                  {sessionDetail.status === 'FAILED' && (
                    <div className="rounded-2xl bg-rose-950/60 border border-rose-500/40 p-5 text-xs text-rose-200">
                      执行中断：{sessionDetail.errorMessage || '服务繁忙，请新建会话重试'}
                    </div>
                  )}

                  {/* Report Reading Sheet */}
                  {(sessionDetail.reportMd || sessionDetail.status === 'WRITING') && (
                    <article className="reading-sheet rounded-3xl p-6 sm:p-8">
                      {sessionDetail.status === 'WRITING' && (
                        <div className="mb-4 inline-flex items-center gap-2 px-3 py-1 rounded-full bg-sky-500/15 text-sky-300 text-xs">
                          <Loader2 className="w-3.5 h-3.5 animate-spin" />
                          <span>Writer 正在基于编号证据池实时流式撰稿...</span>
                        </div>
                      )}

                      <CitationReportRenderer
                        markdown={sessionDetail.reportMd || ''}
                        citations={sessionDetail.citations}
                        onSelectCitation={handleCitationClick}
                      />
                    </article>
                  )}

                  {/* Grounded Multi-turn Follow-up Q&A */}
                  {sessionDetail.status === 'COMPLETED' && (
                    <section className="space-y-4 pt-2">
                      <div className="flex items-center gap-2 text-sm font-semibold text-slate-200">
                        <MessageSquarePlus className="w-4 h-4 text-sky-400" />
                        <span>基于当前报告与编号证据池深度追问</span>
                      </div>

                      {sessionDetail.messages.length > 0 && (
                        <div className="space-y-3">
                          {sessionDetail.messages.map((m) => (
                            <div
                              key={m.id}
                              className={`rounded-2xl p-4 text-sm ${
                                m.role === 'USER'
                                  ? 'bg-sky-950/35 border border-sky-500/30 text-sky-100 ml-8'
                                  : 'reading-sheet text-slate-200 mr-4'
                              }`}
                            >
                              <div className="text-[11px] text-slate-400 mb-1 font-medium">
                                {m.role === 'USER' ? '追问' : 'DeepSight 报告顾问'}
                              </div>
                              {m.role === 'ASSISTANT' ? (
                                <CitationReportRenderer
                                  markdown={m.content}
                                  citations={sessionDetail.citations}
                                  onSelectCitation={handleCitationClick}
                                />
                              ) : (
                                <p className="leading-relaxed">{m.content}</p>
                              )}
                            </div>
                          ))}
                        </div>
                      )}

                      <form
                        onSubmit={handleSendFollowUp}
                        className="liquid-glass rounded-2xl p-2.5 flex items-center gap-2"
                      >
                        <input
                          type="text"
                          value={followUpInput}
                          onChange={(e) => setFollowUpInput(e.target.value)}
                          placeholder="针对报告中的某个架构细节继续追问（回答将自动溯源 [n] 证据池）..."
                          aria-label="输入追问内容"
                          className="flex-1 px-3 py-2 bg-transparent text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none"
                        />
                        <button
                          type="submit"
                          disabled={askingChat || !followUpInput.trim()}
                          className="px-4 py-2 rounded-xl liquid-pill-btn text-xs font-medium text-sky-50 flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
                        >
                          {askingChat ? (
                            <Loader2 className="w-3.5 h-3.5 animate-spin" />
                          ) : (
                            <Send className="w-3.5 h-3.5 text-sky-300" />
                          )}
                          <span>{askingChat ? '思考中...' : '发送追问'}</span>
                        </button>
                      </form>
                    </section>
                  )}
                </div>
              )}
            </div>
          </main>

          {/* Right Topology & Citation Inspector */}
          <TopologyInspector
            status={sessionDetail?.status ?? null}
            reflectionCount={sessionDetail?.reflectionCount ?? 0}
            traceEvents={sessionDetail?.traceEvents ?? []}
            citations={sessionDetail?.citations ?? []}
            activeTab={inspectorTab}
            onTabChange={setInspectorTab}
            highlightedCiteIndex={highlightedCite}
          />
        </div>
      )}
    </div>
  );
};

export default App;
