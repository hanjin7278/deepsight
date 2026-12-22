import React, { useState } from 'react';
import { Compass, Lock, ShieldCheck, Sparkles, User } from 'lucide-react';
import { api } from '../api';
import type { UserVO } from '../types';

interface LoginPageProps {
  onLoginSuccess: (user: UserVO) => void;
}

export const LoginPage: React.FC<LoginPageProps> = ({ onLoginSuccess }) => {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!username.trim() || !password) {
      setErrorMsg('请输入登录账号与访问口令');
      return;
    }
    setSubmitting(true);
    setErrorMsg(null);
    try {
      const user = await api.login(username.trim(), password);
      onLoginSuccess(user);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : '登录验证失败，请核对账号与口令');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="abyss-backdrop min-h-screen flex flex-col justify-center items-center px-4 py-10 relative overflow-hidden">
      {/* Subtle optical horizon line */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute top-0 inset-x-0 h-px bg-gradient-to-r from-transparent via-sky-400/35 to-transparent"
      />

      <div className="w-full max-w-[430px] space-y-6">
        <div className="text-center space-y-2.5">
          <div className="inline-flex items-center justify-center w-12 h-12 rounded-2xl liquid-glass text-sky-300 mb-1">
            <Compass className="w-6 h-6" aria-hidden="true" />
          </div>
          <h1 className="text-2xl font-semibold tracking-tight text-slate-50">
            DeepSight 深见
          </h1>
          <p className="text-sm text-slate-400 leading-relaxed">
            基于 Spring AI Alibaba StateGraph 的多智能体深度调研与私域知识工作台
          </p>
        </div>

        <form onSubmit={handleSubmit} className="liquid-glass rounded-3xl p-7 space-y-5">
          <div className="space-y-1.5">
            <label htmlFor="ds-username" className="block text-xs font-medium text-slate-300">
              访问账号
            </label>
            <div className="relative">
              <User
                aria-hidden="true"
                className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2"
              />
              <input
                id="ds-username"
                type="text"
                autoComplete="username"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                placeholder="输入体验官账号或管理员账号"
                className="w-full pl-10 pr-3.5 py-2.5 rounded-xl bg-slate-950/65 border border-slate-700/70 text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none focus:ring-2 focus:ring-sky-400/60 focus:border-sky-400/60 transition"
              />
            </div>
          </div>

          <div className="space-y-1.5">
            <label htmlFor="ds-password" className="block text-xs font-medium text-slate-300">
              访问口令
            </label>
            <div className="relative">
              <Lock
                aria-hidden="true"
                className="w-4 h-4 text-slate-400 absolute left-3.5 top-1/2 -translate-y-1/2"
              />
              <input
                id="ds-password"
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="输入访问密码"
                className="w-full pl-10 pr-3.5 py-2.5 rounded-xl bg-slate-950/65 border border-slate-700/70 text-sm text-slate-100 placeholder:text-slate-500 focus:outline-none focus:ring-2 focus:ring-sky-400/60 focus:border-sky-400/60 transition"
              />
            </div>
          </div>

          {errorMsg && (
            <div
              role="alert"
              className="rounded-xl bg-rose-950/60 border border-rose-500/40 px-3.5 py-2.5 text-xs text-rose-200 leading-relaxed"
            >
              {errorMsg}
            </div>
          )}

          <button
            type="submit"
            disabled={submitting}
            className="w-full py-2.5 px-4 rounded-xl liquid-pill-btn text-sm font-medium text-sky-50 cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed flex items-center justify-center gap-2 focus:outline-none focus:ring-2 focus:ring-sky-400"
          >
            <Sparkles className="w-4 h-4 text-sky-300" aria-hidden="true" />
            <span>{submitting ? '正在校验凭证...' : '进入工作台'}</span>
          </button>

          <div className="pt-3 border-t border-slate-800/80 flex items-start gap-2.5 text-xs text-slate-400 leading-relaxed">
            <ShieldCheck className="w-4 h-4 text-sky-400 shrink-0 mt-0.5" aria-hidden="true" />
            <span>
              面试体验可使用简历中附带的专属访客账号登录；内置 2 份精选架构调研回放（免配额秒开），并支持发起实时多智能体调研与双路混合检索对比。
            </span>
          </div>
        </form>
      </div>
    </div>
  );
};
