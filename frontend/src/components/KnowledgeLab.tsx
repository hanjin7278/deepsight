import React, { useEffect, useState } from 'react';
import {
  BarChart3,
  BookOpen,
  FilePlus2,
  Layers,
  Loader2,
  Search,
  Sparkles,
} from 'lucide-react';
import { api } from '../api';
import type {
  KbChunkHitVO,
  KbDocumentVO,
  KbSearchCompareVO,
  RagEvalReportVO,
} from '../types';

interface KnowledgeLabProps {
  isAdmin: boolean;
}

const SAMPLE_QUERIES = [
  'SaJsonTemplateForJackson3 报多态反序列化不在白名单怎么配置 sa-json-type.list',
  '169.254.169.254 云元数据 SSRF 如何拦截',
  '浏览器原生 EventSource 无法自定义请求头时怎么安全传递登录态？',
  '为什么不能把 interruptBefore 直接挂在 research 节点上？',
];

export const KnowledgeLab: React.FC<KnowledgeLabProps> = ({ isAdmin }) => {
  const [docs, setDocs] = useState<KbDocumentVO[]>([]);
  const [selectedDocCode, setSelectedDocCode] = useState<string | null>(null);
  const [docChunks, setDocChunks] = useState<KbChunkHitVO[]>([]);
  const [loadingChunks, setLoadingChunks] = useState(false);

  const [query, setQuery] = useState(SAMPLE_QUERIES[0]);
  const [searching, setSearching] = useState(false);
  const [compareResult, setCompareResult] = useState<KbSearchCompareVO | null>(null);

  const [evaluating, setEvaluating] = useState(false);
  const [evalReport, setEvalReport] = useState<RagEvalReportVO | null>(null);

  const [showUpload, setShowUpload] = useState(false);
  const [uploadForm, setUploadForm] = useState({
    docCode: '',
    title: '',
    category: 'RAG_PRACTICE',
    contentMd: '',
  });
  const [uploading, setUploading] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);

  const loadDocs = async () => {
    try {
      const list = await api.listKbDocuments();
      setDocs(list);
    } catch (err) {
      setFeedback(err instanceof Error ? err.message : '加载知识库列表失败');
    }
  };

  useEffect(() => {
    void loadDocs();
  }, []);

  const handleSelectDoc = async (docCode: string) => {
    if (selectedDocCode === docCode) {
      setSelectedDocCode(null);
      setDocChunks([]);
      return;
    }
    setSelectedDocCode(docCode);
    setLoadingChunks(true);
    try {
      const chunks = await api.listKbChunks(docCode);
      setDocChunks(chunks);
    } catch (err) {
      setFeedback(err instanceof Error ? err.message : '读取切片失败');
    } finally {
      setLoadingChunks(false);
    }
  };

  const handleCompare = async (customQuery?: string) => {
    const q = (customQuery ?? query).trim();
    if (!q) return;
    setSearching(true);
    setFeedback(null);
    try {
      const res = await api.compareKbSearch(q, '', 4);
      setCompareResult(res);
    } catch (err) {
      setFeedback(err instanceof Error ? err.message : '执行检索对比失败');
    } finally {
      setSearching(false);
    }
  };

  const handleRunEval = async () => {
    setEvaluating(true);
    setFeedback(null);
    try {
      const rep = await api.evaluateRagBenchmark(4);
      setEvalReport(rep);
    } catch (err) {
      setFeedback(err instanceof Error ? err.message : '运行离线基准评测失败');
    } finally {
      setEvaluating(false);
    }
  };

  const handleUploadSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setUploading(true);
    setFeedback(null);
    try {
      await api.uploadKbDocument(uploadForm);
      setShowUpload(false);
      setUploadForm({ docCode: '', title: '', category: 'RAG_PRACTICE', contentMd: '' });
      await loadDocs();
      setFeedback('文档已完成章节切分并写入 PgVector 1024 维索引');
    } catch (err) {
      setFeedback(err instanceof Error ? err.message : '上传索引失败');
    } finally {
      setUploading(false);
    }
  };

  return (
    <div className="flex-1 overflow-y-auto p-6 space-y-6">
      <div className="max-w-6xl mx-auto space-y-6">
        {/* Header Bar */}
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="text-xl font-semibold text-slate-50">
              私域知识库与双路 RRF 混合检索实验室
            </h2>
            <p className="text-xs text-slate-400 mt-1">
              单实例 PostgreSQL 16 融合 pgvector HNSW 1024 维余弦检索与 pg_trgm 三元组关键词召回（k=60 倒排秩融合）
            </p>
          </div>

          {isAdmin && (
            <div className="flex items-center gap-2.5">
              <button
                type="button"
                onClick={handleRunEval}
                disabled={evaluating}
                className="px-3.5 py-2 rounded-xl liquid-glass-subtle hover:border-sky-400/50 text-xs font-medium text-sky-200 flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
              >
                {evaluating ? (
                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                ) : (
                  <BarChart3 className="w-3.5 h-3.5 text-sky-400" />
                )}
                <span>{evaluating ? '正在评测 20 题基准集...' : '运行 20 题离线基准评测'}</span>
              </button>

              <button
                type="button"
                onClick={() => setShowUpload((v) => !v)}
                className="px-3.5 py-2 rounded-xl liquid-pill-btn text-xs font-medium text-sky-50 flex items-center gap-1.5 cursor-pointer"
              >
                <FilePlus2 className="w-3.5 h-3.5 text-sky-300" />
                <span>上传 Markdown 知识文档</span>
              </button>
            </div>
          )}
        </div>

        {feedback && (
          <div className="rounded-xl bg-sky-950/55 border border-sky-500/40 px-4 py-2.5 text-xs text-sky-200">
            {feedback}
          </div>
        )}

        {/* Admin Upload Drawer */}
        {showUpload && isAdmin && (
          <form onSubmit={handleUploadSubmit} className="liquid-glass rounded-2xl p-5 space-y-4">
            <div className="text-sm font-medium text-slate-100">新增或覆盖更新私域 Markdown 文档</div>
            <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
              <div>
                <label className="block text-xs text-slate-400 mb-1">文档唯一编码 (docCode)</label>
                <input
                  required
                  value={uploadForm.docCode}
                  onChange={(e) => setUploadForm({ ...uploadForm, docCode: e.target.value })}
                  placeholder="如 distributed-tx-guide"
                  className="w-full px-3 py-2 rounded-lg bg-slate-950/70 border border-slate-700 text-xs text-slate-100"
                />
              </div>
              <div>
                <label className="block text-xs text-slate-400 mb-1">文档标题</label>
                <input
                  required
                  value={uploadForm.title}
                  onChange={(e) => setUploadForm({ ...uploadForm, title: e.target.value })}
                  placeholder="输入中文技术文档标题"
                  className="w-full px-3 py-2 rounded-lg bg-slate-950/70 border border-slate-700 text-xs text-slate-100"
                />
              </div>
              <div>
                <label className="block text-xs text-slate-400 mb-1">文档分类</label>
                <input
                  required
                  value={uploadForm.category}
                  onChange={(e) => setUploadForm({ ...uploadForm, category: e.target.value })}
                  className="w-full px-3 py-2 rounded-lg bg-slate-950/70 border border-slate-700 text-xs text-slate-100"
                />
              </div>
            </div>
            <div>
              <label className="block text-xs text-slate-400 mb-1">
                Markdown 正文（自动按 # / ## / ### 章节切分并注入面包屑前缀）
              </label>
              <textarea
                required
                rows={6}
                value={uploadForm.contentMd}
                onChange={(e) => setUploadForm({ ...uploadForm, contentMd: e.target.value })}
                placeholder="# 一级章节&#10;&#10;## 二级小节&#10;&#10;输入技术正文..."
                className="w-full px-3 py-2 rounded-lg bg-slate-950/70 border border-slate-700 text-xs text-slate-100 font-mono-metric"
              />
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowUpload(false)}
                className="px-3.5 py-1.5 rounded-lg text-xs text-slate-400 hover:text-slate-200 cursor-pointer"
              >
                取消
              </button>
              <button
                type="submit"
                disabled={uploading}
                className="px-4 py-1.5 rounded-lg liquid-pill-btn text-xs font-medium text-sky-50 cursor-pointer"
              >
                {uploading ? '正在向量化入库...' : '立即切分并建立索引'}
              </button>
            </div>
          </form>
        )}

        {/* Evaluation Benchmark Report */}
        {evalReport && (
          <div className="liquid-glass rounded-2xl p-5 space-y-4 border border-emerald-400/30">
            <div className="flex items-center justify-between">
              <div className="text-sm font-semibold text-slate-100 flex items-center gap-2">
                <Sparkles className="w-4 h-4 text-emerald-400" />
                <span>20 题离线基准评测结果（Top-{evalReport.topK}）</span>
              </div>
              <span className="text-xs font-mono-metric text-emerald-300">
                专有名词题 Hit@{evalReport.topK}: {(evalReport.identifierHybridHitRate * 100).toFixed(1)}%
              </span>
            </div>

            <div className="grid grid-cols-2 md:grid-cols-4 gap-3">
              <div className="rounded-xl bg-slate-950/65 border border-slate-800 p-3">
                <div className="text-[11px] text-slate-400">纯向量 Hit@{evalReport.topK}</div>
                <div className="text-lg font-mono-metric font-semibold text-slate-200 mt-0.5">
                  {(evalReport.vectorHitRate * 100).toFixed(1)}%
                </div>
              </div>
              <div className="rounded-xl bg-emerald-950/35 border border-emerald-500/35 p-3">
                <div className="text-[11px] text-emerald-300">RRF 混合 Hit@{evalReport.topK}</div>
                <div className="text-lg font-mono-metric font-semibold text-emerald-200 mt-0.5">
                  {(evalReport.hybridHitRate * 100).toFixed(1)}%
                </div>
              </div>
              <div className="rounded-xl bg-slate-950/65 border border-slate-800 p-3">
                <div className="text-[11px] text-slate-400">纯向量 MRR</div>
                <div className="text-lg font-mono-metric font-semibold text-slate-200 mt-0.5">
                  {evalReport.vectorMrr.toFixed(3)}
                </div>
              </div>
              <div className="rounded-xl bg-emerald-950/35 border border-emerald-500/35 p-3">
                <div className="text-[11px] text-emerald-300">RRF 混合 MRR</div>
                <div className="text-lg font-mono-metric font-semibold text-emerald-200 mt-0.5">
                  {evalReport.hybridMrr.toFixed(3)}
                </div>
              </div>
            </div>

            {evalReport.caseHighlights.length > 0 && (
              <div className="space-y-1 text-xs font-mono-metric text-slate-300 bg-slate-950/60 p-3 rounded-xl border border-slate-800">
                {evalReport.caseHighlights.map((line, i) => (
                  <div key={i}>{line}</div>
                ))}
              </div>
            )}
          </div>
        )}

        {/* Search Arena */}
        <div className="liquid-glass rounded-2xl p-5 space-y-4">
          <div className="flex flex-col sm:flex-row gap-2.5">
            <div className="relative flex-1">
              <Search className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter') void handleCompare();
                }}
                placeholder="输入包含专有类名、配置参数或架构语义的查询词..."
                className="w-full pl-10 pr-4 py-2.5 rounded-xl bg-slate-950/70 border border-slate-700/80 text-sm text-slate-100 focus:outline-none focus:ring-2 focus:ring-sky-400/50"
              />
            </div>
            <button
              type="button"
              onClick={() => void handleCompare()}
              disabled={searching}
              className="px-5 py-2.5 rounded-xl liquid-pill-btn text-sm font-medium text-sky-50 cursor-pointer shrink-0 disabled:opacity-50"
            >
              {searching ? '对比检索中...' : '同屏对比双路召回'}
            </button>
          </div>

          <div className="flex flex-wrap gap-2">
            {SAMPLE_QUERIES.map((sq) => (
              <button
                key={sq}
                type="button"
                onClick={() => {
                  setQuery(sq);
                  void handleCompare(sq);
                }}
                className="text-xs px-2.5 py-1 rounded-lg bg-slate-900/75 border border-slate-800 text-slate-300 hover:border-sky-400/45 hover:text-sky-200 cursor-pointer transition"
              >
                {sq}
              </button>
            ))}
          </div>

          {compareResult && (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-4 pt-2">
              {/* Pure Vector Column */}
              <div className="rounded-2xl bg-slate-950/65 border border-slate-800 p-4 space-y-3">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-slate-300">
                    通道 A：纯稠密向量余弦检索 (PgVector HNSW)
                  </span>
                  <span className="text-[11px] font-mono-metric text-slate-400">
                    {compareResult.vectorLatencyMs} ms
                  </span>
                </div>
                {compareResult.vectorHits.map((h, i) => (
                  <div
                    key={h.chunkId}
                    className="rounded-xl bg-slate-900/70 border border-slate-800/90 p-3 space-y-1 text-xs"
                  >
                    <div className="flex items-center justify-between">
                      <span className="font-medium text-slate-200">
                        #{i + 1} {h.title}
                      </span>
                      <span className="font-mono-metric text-[11px] text-slate-400">
                        cos={h.score.toFixed(4)}
                      </span>
                    </div>
                    <div className="text-[11px] text-slate-400 truncate">{h.breadcrumb}</div>
                    <p className="text-[11px] text-slate-400 line-clamp-3 leading-relaxed">
                      {h.content}
                    </p>
                  </div>
                ))}
              </div>

              {/* Hybrid RRF Column */}
              <div className="rounded-2xl bg-sky-950/20 border border-sky-500/35 p-4 space-y-3">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-sky-200">
                    通道 B：向量 + pg_trgm 双路 RRF 混合检索
                  </span>
                  <span className="text-[11px] font-mono-metric text-sky-300">
                    {compareResult.hybridLatencyMs} ms
                  </span>
                </div>
                {compareResult.hybridHits.map((h, i) => (
                  <div
                    key={h.chunkId}
                    className="rounded-xl bg-slate-900/80 border border-sky-500/25 p-3 space-y-1 text-xs"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-medium text-slate-100">
                        #{i + 1} {h.title}
                      </span>
                      <div className="flex items-center gap-1.5 shrink-0">
                        <span
                          className={`px-1.5 py-0.5 rounded text-[10px] font-mono-metric ${
                            h.matchChannel === 'BOTH'
                              ? 'bg-emerald-500/20 text-emerald-300'
                              : h.matchChannel === 'KEYWORD'
                              ? 'bg-amber-500/20 text-amber-300'
                              : 'bg-sky-500/20 text-sky-300'
                          }`}
                        >
                          {h.matchChannel}
                        </span>
                        <span className="font-mono-metric text-[11px] text-sky-300">
                          rrf={h.score.toFixed(4)}
                        </span>
                      </div>
                    </div>
                    <div className="text-[11px] text-emerald-300/90 truncate">{h.breadcrumb}</div>
                    <p className="text-[11px] text-slate-300 line-clamp-3 leading-relaxed">
                      {h.content}
                    </p>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>

        {/* Built-in Documents & Chunk Inspector */}
        <div className="space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-slate-200">
            <BookOpen className="w-4 h-4 text-sky-400" />
            <span>已入库私域技术文档（点击任意文档可展开查看章节面包屑切片）</span>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
            {docs.map((doc) => {
              const expanded = selectedDocCode === doc.docCode;
              return (
                <div
                  key={doc.id}
                  className={`rounded-2xl border p-4 transition ${
                    expanded
                      ? 'bg-slate-900/90 border-sky-400/50 md:col-span-2'
                      : 'bg-slate-900/55 border-slate-800/90 hover:border-slate-700'
                  }`}
                >
                  <button
                    type="button"
                    onClick={() => void handleSelectDoc(doc.docCode)}
                    className="w-full text-left flex items-center justify-between gap-3 cursor-pointer"
                  >
                    <div className="min-w-0">
                      <div className="text-sm font-medium text-slate-100">{doc.title}</div>
                      <div className="text-xs text-slate-400 font-mono-metric mt-0.5">
                        {doc.docCode} · 分类 {doc.category}
                      </div>
                    </div>
                    <span className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-slate-800 text-xs font-mono-metric text-sky-300 shrink-0">
                      <Layers className="w-3.5 h-3.5" />
                      {doc.chunkCount} 切片
                    </span>
                  </button>

                  {expanded && (
                    <div className="mt-4 pt-3 border-t border-slate-800 space-y-2.5">
                      {loadingChunks ? (
                        <div className="text-xs text-slate-400 py-3">正在读取向量表切片...</div>
                      ) : (
                        docChunks.map((ch, idx) => (
                          <div
                            key={ch.chunkId}
                            className="rounded-xl bg-slate-950/75 border border-slate-800 p-3 text-xs space-y-1"
                          >
                            <div className="text-emerald-300 font-medium">
                              切片 #{idx + 1} · {ch.breadcrumb}
                            </div>
                            <pre className="whitespace-pre-wrap text-[11px] text-slate-300 leading-relaxed font-sans">
                              {ch.content}
                            </pre>
                          </div>
                        ))
                      )}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      </div>
    </div>
  );
};
