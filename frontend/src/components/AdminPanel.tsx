import React, { useEffect, useState } from 'react';
import { Check, Copy, KeyRound, Power, ShieldAlert, UserPlus } from 'lucide-react';
import { api } from '../api';
import type { CreatedUserCredentialVO, LoginLogVO, UserAdminVO } from '../types';

export const AdminPanel: React.FC = () => {
  const [users, setUsers] = useState<UserAdminVO[]>([]);
  const [logs, setLogs] = useState<LoginLogVO[]>([]);
  const [newUsername, setNewUsername] = useState('');
  const [newNickname, setNewNickname] = useState('');
  const [newRemark, setNewRemark] = useState('');
  const [createdCred, setCreatedCred] = useState<CreatedUserCredentialVO | null>(null);
  const [copied, setCopied] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const refreshAll = async () => {
    try {
      const [uList, lList] = await Promise.all([api.listUsers(), api.listLoginLogs()]);
      setUsers(uList);
      setLogs(lList);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : '加载管理数据失败');
    }
  };

  useEffect(() => {
    void refreshAll();
  }, []);

  const handleCreateUser = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newUsername.trim()) return;
    setErrorMsg(null);
    try {
      const cred = await api.createUser({
        username: newUsername.trim(),
        nickname: newNickname.trim() || '面试体验官',
        remark: newRemark.trim() || undefined,
      });
      setCreatedCred(cred);
      setNewUsername('');
      setNewNickname('');
      setNewRemark('');
      await refreshAll();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : '创建体验账号失败');
    }
  };

  const handleToggleStatus = async (u: UserAdminVO) => {
    const nextStatus = u.status === 'ENABLED' ? 'DISABLED' : 'ENABLED';
    setErrorMsg(null);
    try {
      await api.updateUser(u.id, { status: nextStatus });
      await refreshAll();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : '更新状态失败');
    }
  };

  const handleResetPwd = async (u: UserAdminVO) => {
    setErrorMsg(null);
    try {
      const cred = await api.resetUserPassword(u.id);
      setCreatedCred(cred);
      await refreshAll();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : '重置密码失败');
    }
  };

  const copyCredential = async () => {
    if (!createdCred) return;
    const text = `DeepSight 体验地址：${window.location.origin}\n体验账号：${createdCred.username}\n访问口令：${createdCred.rawPassword}`;
    await navigator.clipboard.writeText(text);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  return (
    <div className="flex-1 overflow-y-auto p-6">
      <div className="max-w-6xl mx-auto space-y-6">
        <div>
          <h2 className="text-xl font-semibold text-slate-50">
            访客体验账号发放、配额监控与登录安全审计
          </h2>
          <p className="text-xs text-slate-400 mt-1">
            禁用账号或重置随机口令将通过 Sa-Token 立即踢下线该账号全部存量 Redis 会话
          </p>
        </div>

        {errorMsg && (
          <div className="rounded-xl bg-rose-950/60 border border-rose-500/40 px-4 py-2.5 text-xs text-rose-200">
            {errorMsg}
          </div>
        )}

        {/* One-time Password Banner */}
        {createdCred && (
          <div className="liquid-glass rounded-2xl p-4 border border-emerald-400/40 flex flex-wrap items-center justify-between gap-4">
            <div className="space-y-1">
              <div className="text-xs font-semibold text-emerald-300">
                一次性明文口令已生成（数据库仅保存 BCrypt 哈希，关闭后不再显示）
              </div>
              <div className="text-sm font-mono-metric text-slate-100">
                账号：<span className="text-sky-300">{createdCred.username}</span> · 口令：
                <span className="text-amber-300">{createdCred.rawPassword}</span>
              </div>
            </div>
            <button
              type="button"
              onClick={() => void copyCredential()}
              className="px-3.5 py-2 rounded-xl liquid-pill-btn text-xs font-medium text-sky-50 flex items-center gap-1.5 cursor-pointer"
            >
              {copied ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
              <span>{copied ? '已复制简历/微信发送文本' : '一键复制体验卡片'}</span>
            </button>
          </div>
        )}

        {/* Create Guest Form */}
        <form onSubmit={handleCreateUser} className="liquid-glass rounded-2xl p-5 space-y-3">
          <div className="text-sm font-medium text-slate-100 flex items-center gap-2">
            <UserPlus className="w-4 h-4 text-sky-400" />
            <span>新建面试官体验账号 (GUEST)</span>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
            <input
              required
              value={newUsername}
              onChange={(e) => setNewUsername(e.target.value)}
              placeholder="登录名 (如 hr_alibaba)"
              className="px-3 py-2 rounded-xl bg-slate-950/70 border border-slate-700 text-xs text-slate-100"
            />
            <input
              value={newNickname}
              onChange={(e) => setNewNickname(e.target.value)}
              placeholder="显示名称 (默认 面试体验官)"
              className="px-3 py-2 rounded-xl bg-slate-950/70 border border-slate-700 text-xs text-slate-100"
            />
            <input
              value={newRemark}
              onChange={(e) => setNewRemark(e.target.value)}
              placeholder="备注用途 (如 简历公开体验号)"
              className="px-3 py-2 rounded-xl bg-slate-950/70 border border-slate-700 text-xs text-slate-100"
            />
            <button
              type="submit"
              className="px-4 py-2 rounded-xl liquid-pill-btn text-xs font-medium text-sky-50 cursor-pointer"
            >
              生成随机口令并创建
            </button>
          </div>
        </form>

        {/* Users Table */}
        <div className="reading-sheet rounded-2xl overflow-hidden">
          <div className="px-5 py-3.5 border-b border-slate-800 text-sm font-medium text-slate-200">
            系统账号与今日实时用量 ({users.length})
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-xs text-left">
              <thead className="bg-slate-900/80 text-slate-400">
                <tr>
                  <th className="px-4 py-3">用户名 / 昵称</th>
                  <th className="px-4 py-3">角色</th>
                  <th className="px-4 py-3">状态</th>
                  <th className="px-4 py-3">今日已用调研 / 模型调用</th>
                  <th className="px-4 py-3">最近登录 IP</th>
                  <th className="px-4 py-3 text-right">安全操作</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/80">
                {users.map((u) => (
                  <tr key={u.id} className="hover:bg-slate-900/40">
                    <td className="px-4 py-3">
                      <div className="font-medium text-slate-100">{u.username}</div>
                      <div className="text-[11px] text-slate-400">
                        {u.nickname} {u.remark ? `· ${u.remark}` : ''}
                      </div>
                    </td>
                    <td className="px-4 py-3 font-mono-metric text-slate-300">{u.role}</td>
                    <td className="px-4 py-3">
                      <span
                        className={`px-2 py-0.5 rounded-full text-[11px] ${
                          u.status === 'ENABLED'
                            ? 'bg-emerald-500/15 text-emerald-300'
                            : 'bg-rose-500/15 text-rose-300'
                        }`}
                      >
                        {u.status === 'ENABLED' ? '正常启用' : '已禁用'}
                      </span>
                    </td>
                    <td className="px-4 py-3 font-mono-metric text-slate-300">
                      {u.todayUsedSessions} 次调研 / {u.todayUsedModelCalls} 次调用
                    </td>
                    <td className="px-4 py-3 font-mono-metric text-slate-400">
                      {u.lastLoginIp || '-'}
                    </td>
                    <td className="px-4 py-3 text-right space-x-2">
                      {/* 管理员账号不提供重置：重置当前登录管理员会立即踢下线且看不到新口令 */}
                      {u.role !== 'ADMIN' && (
                        <button
                          type="button"
                          onClick={() => void handleResetPwd(u)}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 cursor-pointer"
                        >
                          <KeyRound className="w-3 h-3" />
                          重置口令并踢下线
                        </button>
                      )}
                      {u.role !== 'ADMIN' && (
                        <button
                          type="button"
                          onClick={() => void handleToggleStatus(u)}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 cursor-pointer"
                        >
                          <Power className="w-3 h-3" />
                          {u.status === 'ENABLED' ? '禁用' : '启用'}
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>

        {/* Login Audit Logs */}
        <div className="reading-sheet rounded-2xl overflow-hidden">
          <div className="px-5 py-3.5 border-b border-slate-800 text-sm font-medium text-slate-200 flex items-center gap-2">
            <ShieldAlert className="w-4 h-4 text-sky-400" />
            <span>最近登录安全审计记录 ({logs.length})</span>
          </div>
          <div className="overflow-x-auto max-h-72 overflow-y-auto">
            <table className="w-full text-xs text-left">
              <thead className="bg-slate-900/80 text-slate-400 sticky top-0">
                <tr>
                  <th className="px-4 py-2.5">时间</th>
                  <th className="px-4 py-2.5">尝试账号</th>
                  <th className="px-4 py-2.5">客户端 IP</th>
                  <th className="px-4 py-2.5">结果</th>
                  <th className="px-4 py-2.5">原因说明</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-800/70">
                {logs.slice(0, 30).map((log) => (
                  <tr key={log.id}>
                    <td className="px-4 py-2 font-mono-metric text-slate-400">
                      {new Date(log.createdAt).toLocaleString('zh-CN')}
                    </td>
                    <td className="px-4 py-2 text-slate-200">{log.username}</td>
                    <td className="px-4 py-2 font-mono-metric text-slate-400">{log.clientIp}</td>
                    <td className="px-4 py-2">
                      <span
                        className={`px-1.5 py-0.5 rounded text-[10px] ${
                          log.success
                            ? 'bg-emerald-500/15 text-emerald-300'
                            : 'bg-rose-500/15 text-rose-300'
                        }`}
                      >
                        {log.success ? '成功' : '拦截'}
                      </span>
                    </td>
                    <td className="px-4 py-2 text-slate-400">{log.failReason || '-'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>
  );
};
