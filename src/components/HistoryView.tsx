import React, { useMemo, useState } from 'react';
import {
  ArrowLeft,
  ArrowUpDown,
  Copy,
  ExternalLink,
  Globe,
  History,
  MoreVertical,
  Search,
  Trash2,
} from 'lucide-react';
import { formatAge, prettyHost } from '../lib/scoring';
import type { HistoryEntry } from '../lib/types';

type SortMode = 'recent' | 'az' | 'most_visited';

interface HistoryViewProps {
  entries: HistoryEntry[];
  onBack: () => void;
  onOpen: (url: string) => void;
  onOpenNewTab: (url: string) => void;
  onCopyUrl: (url: string) => void;
  onDelete: (url: string) => void;
  onClearOlder: (days: number) => void;
  onClearAll: () => void;
}

export const HistoryView: React.FC<HistoryViewProps> = ({
  entries,
  onBack,
  onOpen,
  onOpenNewTab,
  onCopyUrl,
  onDelete,
  onClearOlder,
  onClearAll,
}) => {
  const [query, setQuery] = useState('');
  const [sortMode, setSortMode] = useState<SortMode>('recent');
  const [showSortMenu, setShowSortMenu] = useState(false);
  const [showClearMenu, setShowClearMenu] = useState(false);
  const [openRowMenu, setOpenRowMenu] = useState<string | null>(null);
  const [confirmMode, setConfirmMode] = useState<'none' | 'older' | 'all'>('none');

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const list = q
      ? entries.filter(
          (e) => e.url.toLowerCase().includes(q) || e.title.toLowerCase().includes(q)
        )
      : entries;

    return [...list].sort((a, b) => {
      if (sortMode === 'az') {
        return (a.title || a.url).toLowerCase().localeCompare((b.title || b.url).toLowerCase());
      }
      if (sortMode === 'most_visited') {
        return b.visitCount - a.visitCount || b.lastVisited - a.lastVisited;
      }
      return b.lastVisited - a.lastVisited;
    });
  }, [entries, query, sortMode]);

  return (
    <div className="flex h-full flex-col bg-black text-white">
      <header className="flex items-center gap-2 border-b border-white/[0.08] px-3 py-2.5 sm:px-5">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back"
          className="mb-icon-glass flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-[#F5F5F5]"
        >
          <ArrowLeft className="h-[18px] w-[18px]" strokeWidth={2} />
        </button>
        <h1 className="flex-1 text-[17px] font-semibold tracking-tight">History</h1>

        <div className="relative">
          <button
            type="button"
            onClick={() => {
              setShowSortMenu((v) => !v);
              setShowClearMenu(false);
            }}
            aria-label="Sort history"
            title="Sort history"
            className="mb-icon-glass flex h-10 w-10 items-center justify-center rounded-full text-[#F5F5F5]"
          >
            <ArrowUpDown className="h-4 w-4" strokeWidth={2} />
          </button>
          {showSortMenu && (
            <div className="mb-popup absolute right-0 top-[calc(100%+6px)] z-40 w-44 rounded-xl py-1 shadow-2xl">
              {([
                ['recent', 'Most recent'],
                ['az', 'A–Z'],
                ['most_visited', 'Most visited'],
              ] as Array<[SortMode, string]>).map(([mode, label]) => (
                <button
                  key={mode}
                  type="button"
                  onClick={() => {
                    setSortMode(mode);
                    setShowSortMenu(false);
                  }}
                  className={`flex w-full items-center px-4 py-2 text-left text-[13px] transition-colors hover:bg-white/[0.07] ${
                    sortMode === mode ? 'font-semibold text-[#4D6BFE]' : 'text-[#F5F5F5]'
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
          )}
        </div>

        {entries.length > 0 && (
          <div className="relative">
            <button
              type="button"
              onClick={() => {
                setShowClearMenu((v) => !v);
                setShowSortMenu(false);
              }}
              className="rounded-lg px-3 py-2 text-[13px] font-medium text-[#FF6B6B] transition-colors hover:bg-[#FF6B6B]/10"
            >
              Clear
            </button>
            {showClearMenu && (
              <div className="mb-popup absolute right-0 top-[calc(100%+6px)] z-40 w-52 rounded-xl py-1 shadow-2xl">
                <button
                  type="button"
                  onClick={() => {
                    setShowClearMenu(false);
                    setConfirmMode('older');
                  }}
                  className="flex w-full px-4 py-2.5 text-left text-[13px] text-[#F5F5F5] hover:bg-white/[0.07]"
                >
                  Clear older than 30 days
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setShowClearMenu(false);
                    setConfirmMode('all');
                  }}
                  className="flex w-full px-4 py-2.5 text-left text-[13px] text-[#FF6B6B] hover:bg-[#FF6B6B]/10"
                >
                  Clear all
                </button>
              </div>
            )}
          </div>
        )}
      </header>

      <div className="mx-auto flex w-full max-w-3xl flex-1 flex-col overflow-hidden px-4 pt-3 pb-4">
        <div className="mb-url-bar mb-3 flex h-10 shrink-0 items-center rounded-[20px] px-3.5">
          <Search className="mr-2.5 h-4 w-4 shrink-0 text-[#8A8A8A]" strokeWidth={2} />
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search history"
            className="h-full flex-1 bg-transparent text-[14px] text-white placeholder-[#5C5C5C] outline-none"
          />
        </div>

        {filtered.length === 0 ? (
          <div className="flex flex-1 flex-col items-center justify-center text-center text-[#8A8A8A]">
            <History className="mb-3 h-9 w-9 text-[#5C5C5C]" strokeWidth={1.5} />
            <p className="text-[15px] font-medium text-[#F5F5F5]">
              {entries.length === 0 ? 'No history yet' : 'No matches'}
            </p>
          </div>
        ) : (
          <div className="flex-1 space-y-2 overflow-y-auto pr-0.5">
            {filtered.map((entry) => (
              <div
                key={entry.url}
                className="mb-row relative flex items-center gap-3 rounded-xl px-3.5 py-3"
              >
                <button
                  type="button"
                  onClick={() => onOpen(entry.url)}
                  className="flex min-w-0 flex-1 items-center gap-3 text-left"
                >
                  <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-white/[0.06]">
                    {entry.favicon ? (
                      <img
                        src={entry.favicon}
                        alt=""
                        referrerPolicy="no-referrer"
                        className="h-4 w-4 rounded-sm object-contain"
                      />
                    ) : (
                      <Globe className="h-4 w-4 text-[#8A8A8A]" strokeWidth={1.8} />
                    )}
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="truncate text-[14px] font-medium text-white">
                      {entry.title || prettyHost(entry.url) || entry.url}
                    </div>
                    <div className="mt-0.5 flex items-center gap-1.5 text-[12px] text-[#8A8A8A]">
                      <span className="truncate font-mono">{entry.url}</span>
                      <span aria-hidden="true">·</span>
                      <span className="shrink-0 tabular-nums">{formatAge(entry.lastVisited)}</span>
                      {entry.visitCount > 1 && (
                        <>
                          <span aria-hidden="true">·</span>
                          <span className="shrink-0 tabular-nums">{entry.visitCount} visits</span>
                        </>
                      )}
                    </div>
                  </div>
                </button>

                <button
                  type="button"
                  onClick={() => setOpenRowMenu(openRowMenu === entry.url ? null : entry.url)}
                  aria-label="More actions"
                  className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.08] hover:text-white"
                >
                  <MoreVertical className="h-4 w-4" strokeWidth={2} />
                </button>

                {openRowMenu === entry.url && (
                  <div className="mb-popup absolute right-3 top-12 z-30 w-48 rounded-xl py-1 shadow-2xl">
                    <button
                      type="button"
                      onClick={() => {
                        setOpenRowMenu(null);
                        onOpen(entry.url);
                      }}
                      className="flex w-full items-center gap-2.5 px-4 py-2 text-left text-[13px] text-[#F5F5F5] hover:bg-white/[0.07]"
                    >
                      Open
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setOpenRowMenu(null);
                        onOpenNewTab(entry.url);
                      }}
                      className="flex w-full items-center gap-2.5 px-4 py-2 text-left text-[13px] text-[#F5F5F5] hover:bg-white/[0.07]"
                    >
                      <ExternalLink className="h-3.5 w-3.5 text-[#8A8A8A]" />
                      Open in new tab
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setOpenRowMenu(null);
                        onCopyUrl(entry.url);
                      }}
                      className="flex w-full items-center gap-2.5 px-4 py-2 text-left text-[13px] text-[#F5F5F5] hover:bg-white/[0.07]"
                    >
                      <Copy className="h-3.5 w-3.5 text-[#8A8A8A]" />
                      Copy URL
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setOpenRowMenu(null);
                        onDelete(entry.url);
                      }}
                      className="flex w-full items-center gap-2.5 px-4 py-2 text-left text-[13px] text-[#FF6B6B] hover:bg-[#FF6B6B]/10"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                      Delete from history
                    </button>
                  </div>
                )}
              </div>
            ))}
          </div>
        )}
      </div>

      {confirmMode !== 'none' && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
          onClick={() => setConfirmMode('none')}
        >
          <div
            className="mb-popup w-full max-w-sm rounded-2xl p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 className="text-[16px] font-semibold text-white">
              {confirmMode === 'older' ? 'Clear older history?' : 'Clear history?'}
            </h2>
            <p className="mt-2 text-[14px] text-[#8A8A8A]">
              {confirmMode === 'older'
                ? 'Every entry last visited more than 30 days ago will be removed. Recent entries are kept.'
                : 'All browsing history will be removed. This cannot be undone.'}
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmMode('none')}
                className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const mode = confirmMode;
                  setConfirmMode('none');
                  if (mode === 'older') onClearOlder(30);
                  else onClearAll();
                }}
                className="rounded-lg bg-[#FF6B6B]/20 px-4 py-2 text-[13px] font-semibold text-[#FF6B6B] hover:bg-[#FF6B6B]/30"
              >
                Clear
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
