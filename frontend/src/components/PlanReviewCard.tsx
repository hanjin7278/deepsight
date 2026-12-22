import React, { useState } from 'react';
import { Check, Plus, Send, Trash2 } from 'lucide-react';
import type { ResearchPlan, SubQuestionItem } from '../types';

interface PlanReviewCardProps {
  initialPlan: ResearchPlan;
  allowedModes: string[];
  submitting: boolean;
  onApprove: (plan: ResearchPlan) => void;
}

export const PlanReviewCard: React.FC<PlanReviewCardProps> = ({
  initialPlan,
  allowedModes,
  submitting,
  onApprove,
}) => {
  const [objective, setObjective] = useState(initialPlan.objective || '');
  const [items, setItems] = useState<SubQuestionItem[]>(
    initialPlan.subQuestions.map((q, i) => ({
      index: i + 1,
      question: q.question,
      searchHint: q.searchHint || (allowedModes.includes('KB') ? 'KB' : 'WEB'),
      enabled: q.enabled !== false,
    }))
  );

  const canSwitchSource = allowedModes.includes('KB') && allowedModes.includes('WEB');

  const updateQuestion = (idx: number, text: string) => {
    setItems((prev) => prev.map((it, i) => (i === idx ? { ...it, question: text } : it)));
  };

  const toggleEnabled = (idx: number) => {
    setItems((prev) => prev.map((it, i) => (i === idx ? { ...it, enabled: !it.enabled } : it)));
  };

  const toggleSource = (idx: number) => {
    if (!canSwitchSource) return;
    setItems((prev) =>
      prev.map((it, i) =>
        i === idx ? { ...it, searchHint: it.searchHint === 'KB' ? 'WEB' : 'KB' } : it
      )
    );
  };

  const removeItem = (idx: number) => {
    setItems((prev) => prev.filter((_, i) => i !== idx));
  };

  const addItem = () => {
    if (items.length >= 6) return;
    setItems((prev) => [
      ...prev,
      {
        index: prev.length + 1,
        question: '',
        searchHint: allowedModes.includes('KB') ? 'KB' : 'WEB',
        enabled: true,
      },
    ]);
  };

  const validEnabledCount = items.filter((q) => q.enabled && q.question.trim().length > 0).length;

  const handleConfirm = () => {
    if (validEnabledCount === 0) return;
    onApprove({
      objective: objective.trim(),
      subQuestions: items.map((it, i) => ({
        index: i + 1,
        question: it.question.trim(),
        searchHint: it.searchHint,
        enabled: it.enabled,
      })),
    });
  };

  return (
    <div className="liquid-glass rounded-3xl p-6 space-y-5 border border-amber-400/35">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <span className="inline-flex items-center gap-1.5 text-xs font-medium text-amber-300 bg-amber-500/15 border border-amber-400/30 px-2.5 py-1 rounded-full">
            Human-in-the-Loop · 等待确认研究大纲
          </span>
          <h3 className="text-base font-semibold text-slate-100 mt-2">
            审阅或微调拆解出的调研子课题
          </h3>
        </div>
        <span className="text-xs text-slate-400">
          状态已持久化至 PostgreSQL Checkpoint
        </span>
      </div>

      <div className="space-y-1.5">
        <label htmlFor="plan-objective" className="block text-xs font-medium text-slate-300">
          核心调研目标
        </label>
        <input
          id="plan-objective"
          type="text"
          value={objective}
          onChange={(e) => setObjective(e.target.value)}
          className="w-full px-3.5 py-2 rounded-xl bg-slate-950/65 border border-slate-700/75 text-sm text-slate-100 focus:outline-none focus:ring-2 focus:ring-sky-400/50"
        />
      </div>

      <div className="space-y-2.5">
        <div className="flex items-center justify-between">
          <span className="text-xs font-medium text-slate-300">
            子问题拆解与检索通道分配（点击通道标签可切换 KB / WEB）
          </span>
          {items.length < 6 && (
            <button
              type="button"
              onClick={addItem}
              className="inline-flex items-center gap-1 text-xs text-sky-300 hover:text-sky-200 cursor-pointer"
            >
              <Plus className="w-3.5 h-3.5" aria-hidden="true" />
              新增子问题
            </button>
          )}
        </div>

        {items.map((item, idx) => (
          <div
            key={idx}
            className={`flex items-center gap-2.5 p-2.5 rounded-xl border transition ${
              item.enabled
                ? 'bg-slate-950/60 border-slate-700/75'
                : 'bg-slate-950/25 border-slate-800/60 opacity-55'
            }`}
          >
            <button
              type="button"
              onClick={() => toggleEnabled(idx)}
              aria-label={item.enabled ? '取消启用该子问题' : '启用该子问题'}
              className={`w-5 h-5 rounded-md flex items-center justify-center shrink-0 border cursor-pointer ${
                item.enabled
                  ? 'bg-sky-500 border-sky-400 text-slate-950'
                  : 'border-slate-600 text-transparent'
              }`}
            >
              <Check className="w-3.5 h-3.5 stroke-[2.5]" />
            </button>

            <input
              type="text"
              value={item.question}
              onChange={(e) => updateQuestion(idx, e.target.value)}
              placeholder={`输入子问题 ${idx + 1}...`}
              aria-label={`子问题 ${idx + 1}`}
              className="flex-1 bg-transparent text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none"
            />

            <button
              type="button"
              onClick={() => toggleSource(idx)}
              disabled={!canSwitchSource}
              title={canSwitchSource ? '点击切换检索通道' : '当前仅启用单一检索源'}
              className={`px-2 py-0.5 rounded-md text-[11px] font-mono-metric font-semibold shrink-0 border ${
                canSwitchSource ? 'cursor-pointer' : 'cursor-default'
              } ${
                item.searchHint === 'KB'
                  ? 'bg-emerald-500/20 text-emerald-300 border-emerald-500/40'
                  : 'bg-blue-500/20 text-blue-300 border-blue-500/40'
              }`}
            >
              {item.searchHint}
            </button>

            {items.length > 1 && (
              <button
                type="button"
                onClick={() => removeItem(idx)}
                aria-label="删除子问题"
                className="text-slate-500 hover:text-rose-400 p-1 cursor-pointer"
              >
                <Trash2 className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
        ))}
      </div>

      <div className="flex items-center justify-between pt-2">
        <span className="text-xs text-slate-400">
          已启用 {validEnabledCount} 个子问题，确认后将并发调度研究员智能体
        </span>
        <button
          type="button"
          disabled={submitting || validEnabledCount === 0}
          onClick={handleConfirm}
          className="px-5 py-2.5 rounded-xl liquid-pill-btn text-sm font-medium text-sky-50 flex items-center gap-2 cursor-pointer disabled:opacity-50"
        >
          <Send className="w-4 h-4 text-sky-300" aria-hidden="true" />
          <span>{submitting ? '正在恢复检查点...' : '确认大纲并开始深度检索'}</span>
        </button>
      </div>
    </div>
  );
};
