import React from 'react';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import type { CitationVO } from '../types';

interface CitationReportRendererProps {
  markdown: string;
  citations: CitationVO[];
  onSelectCitation: (citeIndex: number) => void;
}

/**
 * 将正文中的 [1]、[2] 文本转换为 Markdown 自定义内联链接协议 cite:1，
 * 再由 ReactMarkdown 的 a 组件接管渲染为可交互的光学角标胶囊，避免拆坏列表与表格 AST。
 */
function transformCitationTags(md: string, maxIndex: number): string {
  if (!md) return '';
  const limit = Math.max(maxIndex, 50);
  return md.replace(/\[(\d{1,3})\](?!\()/g, (full, numStr: string) => {
    const idx = Number.parseInt(numStr, 10);
    if (idx >= 1 && idx <= limit) {
      return `[${idx}](#cite-${idx})`;
    }
    return full;
  });
}

export const CitationReportRenderer: React.FC<CitationReportRendererProps> = ({
  markdown,
  citations,
  onSelectCitation,
}) => {
  const citationMap = React.useMemo(() => {
    const map = new Map<number, CitationVO>();
    for (const c of citations) {
      map.set(c.citeIndex, c);
    }
    return map;
  }, [citations]);

  const processed = React.useMemo(
    () => transformCitationTags(markdown, citations.length),
    [markdown, citations.length]
  );

  return (
    <div className="report-prose">
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        components={{
          a: ({ href, children }) => {
            if (href && href.startsWith('#cite-')) {
              const idx = Number.parseInt(href.replace('#cite-', ''), 10);
              const cite = citationMap.get(idx);
              return (
                <button
                  type="button"
                  onClick={() => onSelectCitation(idx)}
                  title={
                    cite
                      ? `[${idx}] ${cite.sourceType === 'KB' ? '私域知识库' : '公开网页'} · ${cite.title}`
                      : `查看引用来源 [${idx}]`
                  }
                  className="inline-flex items-center justify-center mx-0.5 px-1.5 py-0.5 min-w-[1.35rem] h-[1.2rem] align-baseline text-[11px] font-mono-metric font-semibold rounded-md bg-sky-500/20 text-sky-300 border border-sky-400/40 hover:bg-sky-400/35 hover:text-white transition cursor-pointer focus:outline-none focus:ring-2 focus:ring-sky-400"
                >
                  {children}
                </button>
              );
            }
            return (
              <a
                href={href}
                target="_blank"
                rel="noopener noreferrer"
                className="text-sky-300 underline decoration-sky-400/50 hover:text-sky-200"
              >
                {children}
              </a>
            );
          },
        }}
      >
        {processed}
      </ReactMarkdown>
    </div>
  );
};
