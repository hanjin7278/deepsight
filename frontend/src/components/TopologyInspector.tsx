import React from 'react';
import {
  BookOpen,
  CheckCircle2,
  Clock,
  ExternalLink,
  GitBranch,
  Globe,
  Loader2,
  PauseCircle,
  RotateCcw,
} from 'lucide-react';
import type { CitationVO, SessionStatus, TraceEventVO } from '../types';

interface TopologyInspectorProps {
  status: SessionStatus | null;
  reflectionCount: number;
  traceEvents: TraceEventVO[];
  citations: CitationVO[];
  activeTab: 'topology' | 'citations';
  onTabChange: (tab: 'topology' | 'citations') => void;
  highlightedCiteIndex: number | null;
}

const GRAPH_NODES = [
  { id: 'planner', label: 'Planner', desc: '课题拆解与检索路由' },
  { id: 'plan_review', label: 'Plan Review', desc: 'PostgresSaver 人工确认断点' },
  { id: 'parallel_research', label: 'Parallel Agents', desc: 'KB + Web 双路并发检索' },
  { id: 'critic', label: 'Critic', desc: '证据完备度审校与反思回跳' },
  { id: 'writer', label: 'Writer', desc: '编号证据池流式撰稿' },
];

function resolveNodeState(
  nodeId: string,
  status: SessionStatus | null,
  traces: TraceEventVO[]
): 'idle' | 'active' | 'paused' | 'done' {
  if (!status) return 'idle';
  if (status === 'COMPLETED') return 'done';

  const started = traces.some((t) => t.nodeName === nodeId && t.eventType === 'NODE_START');
  const ended = traces.some((t) => t.nodeName === nodeId && t.eventType === 'NODE_END');

  if (nodeId === 'plan_review' && status === 'WAITING_APPROVAL') {
    return 'paused';
  }
  if (nodeId === 'writer' && status === 'WRITING') {
    return 'active';
  }
  if (started && !ended) {
    return 'active';
  }
  if (ended) {
    return 'done';
  }
  return 'idle';
}

export const TopologyInspector: React.FC<TopologyInspectorProps> = ({
  status,
  reflectionCount,
  traceEvents,
  citations,
  activeTab,
  onTabChange,
  highlightedCiteIndex,
}) => {
  const citationRefs = React.useRef<Map<number, HTMLDivElement>>(new Map());

  React.useEffect(() => {
    if (highlightedCiteIndex && activeTab === 'citations') {
      const el = citationRefs.current.get(highlightedCiteIndex);
      el?.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  }, [highlightedCiteIndex, activeTab]);

  return (
    <aside className="w-full lg:w-[360px] shrink-0 flex flex-col h-full border-t lg:border-t-0 lg:border-l border-slate-800/80 bg-slate-950/45">
      {/* Segmented Liquid Glass Header */}
      <div className="p-3 border-b border-slate-800/80">
        <div className="liquid-glass-subtle rounded-xl p-1 grid grid-cols-2 gap-1">
          <button
            type="button"
            onClick={() => onTabChange('topology')}
            className={`py-1.5 px-2.5 rounded-lg text-xs font-medium flex items-center justify-center gap-1.5 cursor-pointer transition ${
              activeTab === 'topology'
                ? 'bg-sky-500/22 text-sky-200 border border-sky-400/35'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            <GitBranch className="w-3.5 h-3.5" aria-hidden="true" />
            <span>图拓扑与轨迹 ({traceEvents.length})</span>
          </button>
          <button
            type="button"
            onClick={() => onTabChange('citations')}
            className={`py-1.5 px-2.5 rounded-lg text-xs font-medium flex items-center justify-center gap-1.5 cursor-pointer transition ${
              activeTab === 'citations'
                ? 'bg-sky-500/22 text-sky-200 border border-sky-400/35'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            <BookOpen className="w-3.5 h-3.5" aria-hidden="true" />
            <span>编号证据池 [{citations.length}]</span>
          </button>
        </div>
      </div>

      {/* Content Area */}
      <div className="flex-1 overflow-y-auto p-3.5 space-y-4">
        {activeTab === 'topology' ? (
          <>
            {/* StateGraph Node Stepper */}
            <div className="liquid-glass-subtle rounded-2xl p-3.5 space-y-2.5">
              <div className="flex items-center justify-between">
                <span className="text-xs font-medium text-slate-300">
                  StateGraph 有向有环状态图
                </span>
                {reflectionCount > 0 && (
                  <span className="inline-flex items-center gap-1 text-[11px] px-2 py-0.5 rounded-full bg-amber-500/15 text-amber-300 border border-amber-400/30">
                    <RotateCcw className="w-3 h-3" aria-hidden="true" />
                    反思补搜 {reflectionCount} 轮
                  </span>
                )}
              </div>

              <div className="space-y-2">
                {GRAPH_NODES.map((node, idx) => {
                  const st = resolveNodeState(node.id, status, traceEvents);
                  return (
                    <div key={node.id} className="relative">
                      <div
                        className={`flex items-center justify-between px-3 py-2 rounded-xl border text-xs transition ${
                          st === 'active'
                            ? 'bg-sky-500/15 border-sky-400/50 text-sky-100'
                            : st === 'paused'
                            ? 'bg-amber-500/15 border-amber-400/50 text-amber-100'
                            : st === 'done'
                            ? 'bg-slate-900/75 border-emerald-500/30 text-slate-200'
                            : 'bg-slate-900/35 border-slate-800/80 text-slate-500'
                        }`}
                      >
                        <div className="min-w-0">
                          <div className="font-medium flex items-center gap-1.5">
                            <span className="font-mono-metric text-[11px] opacity-75">
                              {idx + 1}.
                            </span>
                            <span>{node.label}</span>
                          </div>
                          <div className="text-[11px] opacity-75 truncate">{node.desc}</div>
                        </div>

                        <div className="shrink-0 ml-2">
                          {st === 'active' && (
                            <Loader2 className="w-4 h-4 text-sky-400 animate-spin" aria-label="运行中" />
                          )}
                          {st === 'paused' && (
                            <PauseCircle className="w-4 h-4 text-amber-400" aria-label="等待人工确认" />
                          )}
                          {st === 'done' && (
                            <CheckCircle2 className="w-4 h-4 text-emerald-400" aria-label="已完成" />
                          )}
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>

            {/* Chronological Event Timeline */}
            <div className="space-y-2">
              <div className="text-xs font-medium text-slate-400 px-1">可观测执行轨迹流</div>
              {traceEvents.length === 0 ? (
                <div className="text-xs text-slate-500 px-1 py-6 text-center">
                  发起或选择一个调研课题后，这里将实时呈现节点流转、工具调用与 Token 消耗。
                </div>
              ) : (
                <div className="space-y-2">
                  {traceEvents.map((ev) => (
                    <div
                      key={ev.seqNo}
                      className="rounded-xl bg-slate-900/65 border border-slate-800/85 p-2.5 text-xs space-y-1"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-mono-metric font-medium text-sky-300">
                          #{ev.seqNo} {ev.nodeName}
                        </span>
                        <span
                          className={`text-[10px] px-1.5 py-0.5 rounded font-mono-metric ${
                            ev.eventType === 'CRITIQUE_RETRY'
                              ? 'bg-amber-500/20 text-amber-300'
                              : ev.eventType === 'HITL_PAUSE'
                              ? 'bg-amber-500/20 text-amber-200'
                              : ev.eventType === 'TOOL_CALL'
                              ? 'bg-indigo-500/20 text-indigo-300'
                              : ev.eventType === 'ERROR'
                              ? 'bg-rose-500/20 text-rose-300'
                              : 'bg-slate-800 text-slate-300'
                          }`}
                        >
                          {ev.eventType}
                        </span>
                      </div>

                      {ev.payload && Object.keys(ev.payload).length > 0 && (
                        <div className="text-[11px] text-slate-400 break-words leading-relaxed">
                          {ev.payload.query ? (
                            <span>
                              检索词：<code className="text-sky-200">{String(ev.payload.query)}</code>
                              {ev.payload.hitCount !== undefined && ` · 命中 ${String(ev.payload.hitCount)} 条`}
                            </span>
                          ) : ev.payload.reason ? (
                            <span>{String(ev.payload.reason)}</span>
                          ) : ev.payload.message ? (
                            <span>{String(ev.payload.message)}</span>
                          ) : (
                            <span className="font-mono-metric text-[10px] text-slate-400">
                              {JSON.stringify(ev.payload)}
                            </span>
                          )}
                        </div>
                      )}

                      {(ev.tokens > 0 || ev.durationMs > 0) && (
                        <div className="flex items-center gap-3 text-[10px] text-slate-500 font-mono-metric pt-0.5">
                          {ev.durationMs > 0 && (
                            <span className="inline-flex items-center gap-1">
                              <Clock className="w-3 h-3" aria-hidden="true" />
                              {(ev.durationMs / 1000).toFixed(2)}s
                            </span>
                          )}
                          {ev.tokens > 0 && <span>{ev.tokens} tokens</span>}
                        </div>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </div>
          </>
        ) : (
          /* Citations Pool Tab */
          <div className="space-y-2.5">
            {citations.length === 0 ? (
              <div className="text-xs text-slate-500 py-8 text-center">
                检索智能体召回的私域切片与外部网页将在此按 [1..N] 编号归档。
              </div>
            ) : (
              citations.map((c) => {
                const isHighlighted = highlightedCiteIndex === c.citeIndex;
                const isWeb = c.sourceType === 'WEB' && c.urlOrDoc.startsWith('http');
                return (
                  <div
                    key={c.citeIndex}
                    ref={(el) => {
                      if (el) citationRefs.current.set(c.citeIndex, el);
                    }}
                    className={`rounded-2xl p-3 border text-xs space-y-1.5 transition ${
                      isHighlighted
                        ? 'bg-sky-500/16 border-sky-400 ring-1 ring-sky-400/50'
                        : 'bg-slate-900/65 border-slate-800/85 hover:border-slate-700'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex items-center gap-1.5 min-w-0">
                        <span className="inline-flex items-center justify-center px-1.5 py-0.5 rounded bg-sky-500/20 text-sky-300 font-mono-metric font-semibold text-[11px]">
                          [{c.citeIndex}]
                        </span>
                        <span
                          className={`inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-medium ${
                            c.sourceType === 'KB'
                              ? 'bg-emerald-500/15 text-emerald-300 border border-emerald-500/30'
                              : 'bg-blue-500/15 text-blue-300 border border-blue-500/30'
                          }`}
                        >
                          {c.sourceType === 'KB' ? (
                            <>
                              <BookOpen className="w-2.5 h-2.5" aria-hidden="true" />
                              私域知识
                            </>
                          ) : (
                            <>
                              <Globe className="w-2.5 h-2.5" aria-hidden="true" />
                              公开网页
                            </>
                          )}
                        </span>
                      </div>

                      {isWeb && (
                        <a
                          href={c.urlOrDoc}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="text-slate-400 hover:text-sky-300 shrink-0"
                          aria-label={`打开外部链接 ${c.title}`}
                        >
                          <ExternalLink className="w-3.5 h-3.5" />
                        </a>
                      )}
                    </div>

                    <div className="font-medium text-slate-100 leading-snug">{c.title}</div>

                    {c.section && (
                      <div className="text-[11px] text-emerald-300/90 truncate">
                        章节：{c.section}
                      </div>
                    )}

                    <p className="text-[11px] text-slate-400 leading-relaxed line-clamp-4">
                      {c.snippet}
                    </p>
                  </div>
                );
              })
            )}
          </div>
        )}
      </div>
    </aside>
  );
};
