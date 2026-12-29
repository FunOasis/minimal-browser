import React, { useState } from 'react';
import { ExternalLink, Minus, Plus, X } from 'lucide-react';
import type { ReadableArticle } from '../lib/readerMode';

type ReaderTheme = 'obsidian' | 'sepia' | 'paper';

interface ReaderViewProps {
  article: ReadableArticle;
  onClose: () => void;
}

const THEME_STYLES: Record<ReaderTheme, { shell: string; meta: string; border: string; quote: string; code: string; activeBtn: string }> = {
  obsidian: {
    shell: 'bg-[#0B0B0D] text-[#EAEAEF]',
    meta: 'text-[#8E8E98]',
    border: 'border-white/[0.1]',
    quote: 'border-[#4D6BFE] bg-white/[0.03] text-[#CFCFD8]',
    code: 'bg-white/[0.06] text-[#D8E2FF]',
    activeBtn: 'bg-[#4D6BFE] text-white',
  },
  sepia: {
    shell: 'bg-[#F4ECD8] text-[#2B241A]',
    meta: 'text-[#6D5F49]',
    border: 'border-[#2B241A]/15',
    quote: 'border-[#8C6D3F] bg-[#2B241A]/[0.05] text-[#453928]',
    code: 'bg-[#2B241A]/[0.08] text-[#2B241A]',
    activeBtn: 'bg-[#2B241A] text-[#F4ECD8]',
  },
  paper: {
    shell: 'bg-[#FAFAFA] text-[#171717]',
    meta: 'text-[#52525B]',
    border: 'border-black/10',
    quote: 'border-[#4D6BFE] bg-black/[0.03] text-[#3F3F46]',
    code: 'bg-black/[0.06] text-[#18181B]',
    activeBtn: 'bg-[#171717] text-white',
  },
};

export const ReaderView: React.FC<ReaderViewProps> = ({ article, onClose }) => {
  const [theme, setTheme] = useState<ReaderTheme>('obsidian');
  const [fontSize, setFontSize] = useState(18);
  const styles = THEME_STYLES[theme];

  return (
    <div className={`flex h-full flex-col overflow-hidden ${styles.shell}`}>
      <div className={`flex shrink-0 flex-wrap items-center justify-between gap-2 border-b px-4 py-2.5 sm:px-6 ${styles.border}`}>
        <div className={`flex items-center gap-2 text-[12px] font-medium ${styles.meta}`}>
          <span>Reader Mode</span>
          <span>·</span>
          <span className="tabular-nums">{article.readingMinutes} min read</span>
        </div>

        <div className="flex items-center gap-2">
          <div className={`flex items-center overflow-hidden rounded-lg border ${styles.border}`}>
            {(['obsidian', 'sepia', 'paper'] as ReaderTheme[]).map((t) => (
              <button
                key={t}
                type="button"
                onClick={() => setTheme(t)}
                className={`px-2.5 py-1 text-[11px] font-medium capitalize transition-colors ${
                  theme === t ? styles.activeBtn : `${styles.meta} hover:opacity-80`
                }`}
              >
                {t}
              </button>
            ))}
          </div>

          <div className={`flex items-center overflow-hidden rounded-lg border ${styles.border}`}>
            <button
              type="button"
              onClick={() => setFontSize((s) => Math.max(14, s - 2))}
              aria-label="Decrease text size"
              className="flex h-7 w-7 items-center justify-center hover:opacity-75"
            >
              <Minus className="h-3.5 w-3.5" />
            </button>
            <span className={`px-1.5 text-[11px] font-medium tabular-nums ${styles.meta}`}>
              {fontSize}
            </span>
            <button
              type="button"
              onClick={() => setFontSize((s) => Math.min(26, s + 2))}
              aria-label="Increase text size"
              className="flex h-7 w-7 items-center justify-center hover:opacity-75"
            >
              <Plus className="h-3.5 w-3.5" />
            </button>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="Exit reader mode"
            title="Exit reader mode (Esc)"
            className="flex h-8 w-8 items-center justify-center rounded-full hover:bg-black/10 dark:hover:bg-white/10"
          >
            <X className="h-4 w-4" strokeWidth={2} />
          </button>
        </div>
      </div>

      <article className="flex-1 overflow-y-auto px-5 py-8 sm:px-8 sm:py-12">
        <div className="mx-auto w-full max-w-[68ch]">
          <header className={`mb-8 border-b pb-6 ${styles.border}`}>
            <div className={`mb-2 text-[12px] font-medium uppercase tracking-wider ${styles.meta}`}>
              {article.siteName}
            </div>
            <h1 className="text-[28px] font-bold leading-[1.22] tracking-tight sm:text-[34px]">
              {article.title}
            </h1>
            <div className={`mt-3 flex flex-wrap items-center gap-x-3 gap-y-1 text-[13px] ${styles.meta}`}>
              {article.byline && <span>By {article.byline}</span>}
              <span className="tabular-nums">{article.wordCount.toLocaleString()} words</span>
              <a
                href={article.url}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1 underline decoration-current/40 underline-offset-2 hover:opacity-80"
              >
                Original
                <ExternalLink className="h-3 w-3" />
              </a>
            </div>
          </header>

          <div
            className="space-y-5 leading-[1.72]"
            style={{ fontSize: `${fontSize}px` }}
          >
            {article.blocks.map((block, idx) => {
              if (block.type === 'heading') {
                return block.level === 2 ? (
                  <h2 key={idx} className="pt-4 text-[1.3em] font-semibold leading-snug tracking-tight">
                    {block.text}
                  </h2>
                ) : (
                  <h3 key={idx} className="pt-2 text-[1.12em] font-semibold leading-snug">
                    {block.text}
                  </h3>
                );
              }
              if (block.type === 'paragraph') {
                return <p key={idx}>{block.text}</p>;
              }
              if (block.type === 'quote') {
                return (
                  <blockquote
                    key={idx}
                    className={`rounded-r-lg border-l-[3px] px-4 py-3 italic ${styles.quote}`}
                  >
                    {block.text}
                  </blockquote>
                );
              }
              if (block.type === 'code') {
                return (
                  <pre
                    key={idx}
                    className={`overflow-x-auto rounded-xl p-4 font-mono text-[0.8em] leading-relaxed ${styles.code}`}
                  >
                    <code>{block.text}</code>
                  </pre>
                );
              }
              if (block.type === 'list') {
                const ListTag = block.ordered ? 'ol' : 'ul';
                return (
                  <ListTag
                    key={idx}
                    className={`space-y-1.5 pl-6 ${block.ordered ? 'list-decimal' : 'list-disc'}`}
                  >
                    {block.items.map((item, i) => (
                      <li key={i}>{item}</li>
                    ))}
                  </ListTag>
                );
              }
              if (block.type === 'image') {
                return (
                  <figure key={idx} className="my-6">
                    <img
                      src={block.src}
                      alt={block.alt}
                      loading="lazy"
                      referrerPolicy="no-referrer"
                      className="max-h-[70vh] w-full rounded-xl object-contain"
                    />
                    {block.alt && (
                      <figcaption className={`mt-2 text-center text-[12px] ${styles.meta}`}>
                        {block.alt}
                      </figcaption>
                    )}
                  </figure>
                );
              }
              return null;
            })}
          </div>
        </div>
      </article>
    </div>
  );
};
