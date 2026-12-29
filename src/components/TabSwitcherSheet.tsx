import React from 'react';
import { Globe, Plus, Snowflake, X } from 'lucide-react';
import { prettyHost } from '../lib/scoring';
import type { TabState } from '../lib/types';

interface TabSwitcherSheetProps {
  open: boolean;
  tabs: TabState[];
  activeIndex: number;
  onClose: () => void;
  onSelect: (index: number) => void;
  onCloseTab: (index: number) => void;
  onNewTab: () => void;
}

export const TabSwitcherSheet: React.FC<TabSwitcherSheetProps> = ({
  open,
  tabs,
  activeIndex,
  onClose,
  onSelect,
  onCloseTab,
  onNewTab,
}) => {
  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex flex-col justify-end bg-black/55 backdrop-blur-[2px]"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="Tabs"
    >
      <div
        className="mb-sheet mx-auto w-full max-w-3xl rounded-t-[20px] px-4 pb-4 pt-4 shadow-2xl shadow-black/80"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-3 flex items-center justify-between">
          <h2 className="text-[16px] font-bold text-white">Tabs</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full text-[#8A8A8A] transition-colors hover:bg-white/[0.08] hover:text-white"
          >
            <X className="h-[18px] w-[18px]" strokeWidth={2} />
          </button>
        </div>

        <div className="grid max-h-[60vh] grid-cols-2 gap-2.5 overflow-y-auto pr-0.5 sm:grid-cols-3">
          {tabs.map((tab, idx) => {
            const isActive = idx === activeIndex;
            const host = prettyHost(tab.url);
            const title = tab.title || host || 'New Tab';
            const subtitle = tab.url.startsWith('minimal://') ? 'New Tab' : tab.url;

            return (
              <div
                key={tab.id}
                onClick={() => {
                  onSelect(idx);
                  onClose();
                }}
                role="button"
                tabIndex={0}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    onSelect(idx);
                    onClose();
                  }
                }}
                className={`group relative flex min-h-[108px] cursor-pointer flex-col justify-between rounded-[12px] p-3 transition-colors ${
                  isActive
                    ? 'border-[1.5px] border-[#4D6BFE] bg-[#4D6BFE]/10'
                    : 'border border-white/[0.12] bg-white/[0.07] hover:bg-white/[0.1]'
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="flex min-w-0 items-center gap-1.5">
                    <span className="text-[11px] font-semibold tabular-nums text-[#8A8A8A]">
                      {idx + 1}
                    </span>
                    {tab.favicon ? (
                      <img
                        src={tab.favicon}
                        alt=""
                        referrerPolicy="no-referrer"
                        className="h-3.5 w-3.5 shrink-0 rounded-sm object-contain"
                      />
                    ) : (
                      <Globe className="h-3.5 w-3.5 shrink-0 text-[#8A8A8A]" strokeWidth={1.8} />
                    )}
                    {tab.frozen && (
                      <span title="Frozen (idle)" className="text-[#8A8A8A]">
                        <Snowflake className="h-3 w-3" strokeWidth={2} />
                      </span>
                    )}
                  </div>
                  <button
                    type="button"
                    aria-label="Close tab"
                    onClick={(e) => {
                      e.stopPropagation();
                      onCloseTab(idx);
                    }}
                    className="-mr-1 -mt-1 flex h-6 w-6 shrink-0 items-center justify-center rounded-full text-[#8A8A8A] transition-colors hover:bg-white/[0.14] hover:text-white"
                  >
                    <X className="h-3.5 w-3.5" strokeWidth={2} />
                  </button>
                </div>

                <div className="mt-2 min-w-0">
                  <div className="truncate text-[13px] font-semibold text-white">
                    {title}
                  </div>
                  <div className="mt-0.5 truncate font-mono text-[11px] text-[#8A8A8A]">
                    {subtitle}
                  </div>
                </div>
              </div>
            );
          })}
        </div>

        <button
          type="button"
          onClick={() => {
            onNewTab();
            onClose();
          }}
          className="mt-3 flex h-11 w-full items-center justify-center gap-1.5 rounded-[12px] border border-white/[0.14] bg-white/[0.08] text-[14px] font-medium text-white transition-colors hover:bg-white/[0.14] focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4D6BFE]"
        >
          <Plus className="h-4 w-4" strokeWidth={2} />
          New tab
        </button>
      </div>
    </div>
  );
};
