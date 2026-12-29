import React, { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  ArrowRight,
  BookOpen,
  Menu,
  X,
  Globe,
  Shield,
} from 'lucide-react';
import { displayUrl, getSuggestions, prettyHost } from '../lib/scoring';
import type { HistoryEntry, TabState } from '../lib/types';

interface TopBarProps {
  tab: TabState;
  activeIndex: number;
  totalTabs: number;
  history: HistoryEntry[];
  findOpen: boolean;
  findQuery: string;
  findActive: number;
  findTotal: number;
  onBack: () => void;
  onForward: () => void;
  onNavigate: (input: string) => void;
  onOpenTabs: () => void;
  onToggleJs: () => void;
  onShowBlocked: () => void;
  onToggleMenu: () => void;
  onFindQueryChange: (q: string) => void;
  onFindNext: (forward: boolean) => void;
  onFindClose: () => void;
  readerAvailable?: boolean;
  readerActive?: boolean;
  onToggleReader?: () => void;
  addressInputRef?: React.RefObject<HTMLInputElement | null>;
  menuButtonRef: React.RefObject<HTMLButtonElement | null>;
}

export const TopBar: React.FC<TopBarProps> = ({
  tab,
  activeIndex,
  totalTabs,
  history,
  findOpen,
  findQuery,
  findActive,
  findTotal,
  onBack,
  onForward,
  onNavigate,
  onOpenTabs,
  onToggleJs,
  onShowBlocked,
  onToggleMenu,
  onFindQueryChange,
  onFindNext,
  onFindClose,
  readerAvailable = false,
  readerActive = false,
  onToggleReader,
  addressInputRef,
  menuButtonRef,
}) => {
  const [inputVal, setInputVal] = useState(displayUrl(tab.url));
  const [focused, setFocused] = useState(false);
  const [faviconError, setFaviconError] = useState(false);
  const localInputRef = useRef<HTMLInputElement>(null);
  const inputRef = addressInputRef ?? localInputRef;
  const findInputRef = useRef<HTMLInputElement>(null);
  const urlWrapRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setFaviconError(false);
    if (!focused) {
      setInputVal(displayUrl(tab.url));
    }
  }, [tab.id, tab.url, tab.favicon, focused]);

  useEffect(() => {
    if (findOpen) {
      setTimeout(() => findInputRef.current?.focus(), 60);
    }
  }, [findOpen]);

  const suggestions = focused ? getSuggestions(history, inputVal, 6) : [];
  const canGoBack = tab.historyIndex > 0;
  const canGoForward = tab.historyIndex < tab.historyStack.length - 1;

  const handleAddressSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const v = inputVal.trim();
    if (!v) return;
    setFocused(false);
    inputRef.current?.blur();
    onNavigate(v);
  };

  return (
    <div className="relative z-30 bg-black">
      {!findOpen ? (
        <div className="flex items-center gap-2 px-2 py-2 sm:px-3">
          <button
            type="button"
            onClick={onBack}
            disabled={!canGoBack}
            aria-label="Back"
            title="Back"
            className="mb-icon-glass hidden h-10 w-10 shrink-0 items-center justify-center rounded-full text-[#F5F5F5] disabled:cursor-default disabled:opacity-30 sm:flex focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4D6BFE]"
          >
            <ArrowLeft className="h-[18px] w-[18px]" strokeWidth={2} />
          </button>

          <button
            type="button"
            onClick={onForward}
            disabled={!canGoForward}
            aria-label="Forward"
            title="Forward"
            className="mb-icon-glass flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-[#F5F5F5] disabled:cursor-default disabled:opacity-30 focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4D6BFE]"
          >
            <ArrowRight className="h-[18px] w-[18px]" strokeWidth={2} />
          </button>

          <button
            type="button"
            onClick={onOpenTabs}
            aria-label="Open tabs"
            title="Open tabs"
            className="mb-tab-badge flex h-8 min-w-[44px] shrink-0 items-center justify-center rounded-[10px] px-2 text-[13px] font-bold tabular-nums text-white transition-colors hover:border-white/25 focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4D6BFE]"
          >
            {activeIndex + 1}/{totalTabs}
          </button>

          <div ref={urlWrapRef} className="relative min-w-0 flex-1">
            <form
              onSubmit={handleAddressSubmit}
              className="mb-url-bar flex h-10 items-center rounded-[20px] pl-3.5 pr-1"
              autoComplete="off"
            >
              {tab.url && !tab.url.startsWith('minimal://') && (
                <div className="mr-2 flex h-4 w-4 shrink-0 items-center justify-center">
                  {tab.favicon && !faviconError ? (
                    <img
                      src={tab.favicon}
                      alt=""
                      referrerPolicy="no-referrer"
                      onError={() => setFaviconError(true)}
                      className="h-4 w-4 rounded-sm object-contain"
                    />
                  ) : (
                    <Globe className="h-3.5 w-3.5 text-[#8A8A8A]" strokeWidth={1.8} />
                  )}
                </div>
              )}

              <input
                ref={inputRef}
                type="text"
                value={inputVal}
                onChange={(e) => setInputVal(e.target.value)}
                onFocus={(e) => {
                  setFocused(true);
                  const target = e.currentTarget;
                  setTimeout(() => target.select(), 0);
                }}
                onBlur={() => {
                  setTimeout(() => {
                    setFocused(false);
                    setInputVal(displayUrl(tab.url));
                  }, 140);
                }}
                placeholder="Search or type URL"
                autoComplete="off"
                autoCapitalize="off"
                autoCorrect="off"
                spellCheck={false}
                aria-label="Address bar"
                className="h-full min-w-0 flex-1 bg-transparent text-[14px] text-white placeholder-[#5C5C5C] outline-none"
              />

              {readerAvailable && onToggleReader && (
                <button
                  type="button"
                  onClick={onToggleReader}
                  aria-label={readerActive ? 'Exit reader mode' : 'Enter reader mode'}
                  title={readerActive ? 'Exit Reader Mode' : 'Reader Mode'}
                  className={`ml-1 flex h-[24px] w-[26px] shrink-0 items-center justify-center rounded-[6px] transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4D6BFE] ${
                    readerActive
                      ? 'bg-[#4D6BFE]/25 text-[#9CB0FF]'
                      : 'text-white/55 hover:bg-white/[0.1] hover:text-white'
                  }`}
                >
                  <BookOpen className="h-3.5 w-3.5" strokeWidth={2} />
                </button>
              )}

              <button
                type="button"
                onClick={onToggleJs}
                aria-label="Toggle JavaScript for this tab"
                title={tab.javaScriptEnabled ? 'JavaScript ON (click to disable)' : 'JavaScript OFF (click to enable)'}
                className={`ml-1.5 mr-1 flex h-[22px] min-w-[26px] shrink-0 items-center justify-center rounded-[6px] px-1.5 text-[10px] font-bold tracking-[0.08em] transition-colors focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4D6BFE] ${
                  tab.javaScriptEnabled
                    ? 'bg-white/[0.06] text-white/45 hover:bg-white/[0.12] hover:text-white/75'
                    : 'border border-[#FF6B6B]/40 bg-[#FF6B6B]/20 text-[#FF6B6B]'
                }`}
              >
                JS
              </button>

              {tab.blockedCount > 0 && (
                <button
                  type="button"
                  onClick={onShowBlocked}
                  aria-label="Blocked on this page"
                  title={`${tab.blockedCount} blocked on this page`}
                  className="mr-1.5 flex h-[22px] min-w-[22px] shrink-0 items-center justify-center gap-0.5 rounded-[6px] border border-[#4ADE80]/35 bg-[#4ADE80]/15 px-1.5 text-[10px] font-bold tabular-nums text-[#8FE3AE] transition-colors hover:bg-[#4ADE80]/25 focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4ADE80]"
                >
                  <Shield className="h-2.5 w-2.5" strokeWidth={2.5} />
                  {tab.blockedCount}
                </button>
              )}
            </form>

            {suggestions.length > 0 && (
              <div
                className="mb-popup absolute left-0 right-0 top-[calc(100%+4px)] z-50 overflow-hidden rounded-xl shadow-2xl shadow-black/70"
                role="listbox"
              >
                {suggestions.map((entry) => (
                  <button
                    key={entry.url}
                    type="button"
                    onMouseDown={(e) => {
                      e.preventDefault();
                      setFocused(false);
                      setInputVal(displayUrl(entry.url));
                      inputRef.current?.blur();
                      onNavigate(entry.url);
                    }}
                    className="flex w-full flex-col items-start border-b border-white/[0.08] px-4 py-2.5 text-left transition-colors last:border-b-0 hover:bg-white/[0.06]"
                  >
                    <span className="w-full truncate text-[13px] font-medium text-[#F5F5F5]">
                      {entry.title || prettyHost(entry.url)}
                    </span>
                    <span className="w-full truncate font-mono text-[11px] text-[#8A8A8A]">
                      {entry.url}
                    </span>
                  </button>
                ))}
              </div>
            )}
          </div>

          <button
            ref={menuButtonRef}
            type="button"
            onClick={onToggleMenu}
            aria-label="Menu"
            title="Menu"
            className="mb-icon-glass flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px] text-[#F5F5F5] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4D6BFE]"
          >
            <Menu className="h-[18px] w-[18px]" strokeWidth={2} />
          </button>
        </div>
      ) : (
        <div className="flex items-center gap-2 px-2 py-2 sm:px-3">
          <div className="mb-url-bar flex h-10 min-w-0 flex-1 items-center rounded-[20px] pl-3.5 pr-1">
            <input
              ref={findInputRef}
              type="text"
              value={findQuery}
              onChange={(e) => onFindQueryChange(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === 'Enter') {
                  e.preventDefault();
                  onFindNext(!e.shiftKey);
                } else if (e.key === 'Escape') {
                  onFindClose();
                }
              }}
              placeholder="Find in page"
              aria-label="Find in page"
              className="h-full min-w-0 flex-1 bg-transparent text-[14px] text-white placeholder-[#5C5C5C] outline-none"
            />
            {findQuery.trim() && (
              <span
                className={`ml-1 mr-2 shrink-0 text-[12px] tabular-nums ${
                  findTotal === 0 ? 'text-[#FF6B6B]' : 'text-[#8A8A8A]'
                }`}
              >
                {findTotal === 0 ? 'No matches' : `${findActive}/${findTotal}`}
              </span>
            )}
            <button
              type="button"
              onClick={() => onFindNext(false)}
              disabled={findTotal === 0}
              aria-label="Previous match"
              className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-[#F5F5F5] hover:bg-white/[0.08] disabled:opacity-30"
            >
              <ArrowLeft className="h-4 w-4" strokeWidth={2} />
            </button>
            <button
              type="button"
              onClick={() => onFindNext(true)}
              disabled={findTotal === 0}
              aria-label="Next match"
              className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-[#F5F5F5] hover:bg-white/[0.08] disabled:opacity-30"
            >
              <ArrowRight className="h-4 w-4" strokeWidth={2} />
            </button>
          </div>
          <button
            type="button"
            onClick={onFindClose}
            aria-label="Close find"
            className="mb-icon-glass flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px] text-[#F5F5F5]"
          >
            <X className="h-[18px] w-[18px]" strokeWidth={2} />
          </button>
        </div>
      )}

      {/* 2px Progress indicator */}
      <div className="h-[2px] w-full overflow-hidden bg-transparent">
        {tab.loading && (
          <div
            className="h-full bg-[#4D6BFE] transition-[width] duration-200 ease-out"
            style={{ width: `${Math.max(8, Math.min(100, tab.progress))}%` }}
          />
        )}
      </div>
    </div>
  );
};
