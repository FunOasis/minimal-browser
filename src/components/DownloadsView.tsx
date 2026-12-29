import React from 'react';
import {
  ArrowLeft,
  Copy,
  Download,
  FileText,
  Trash2,
  X,
} from 'lucide-react';
import { formatAge, formatBytes } from '../lib/scoring';
import type { DownloadEntry } from '../lib/types';

interface DownloadsViewProps {
  entries: DownloadEntry[];
  onBack: () => void;
  onDownloadAgain: (url: string, name: string) => void;
  onCancel?: (id: number) => void;
  onCopyUrl: (url: string) => void;
  onDelete: (id: number) => void;
  onClearCompleted: () => void;
}

export const DownloadsView: React.FC<DownloadsViewProps> = ({
  entries,
  onBack,
  onDownloadAgain,
  onCancel,
  onCopyUrl,
  onDelete,
  onClearCompleted,
}) => {
  const hasCompleted = entries.some((e) => e.status === 'completed');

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
        <h1 className="flex-1 text-[17px] font-semibold tracking-tight">Downloads</h1>

        {hasCompleted && (
          <button
            type="button"
            onClick={onClearCompleted}
            className="rounded-lg px-3 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.07] hover:text-white"
          >
            Clear completed
          </button>
        )}
      </header>

      <div className="mx-auto flex w-full max-w-3xl flex-1 flex-col overflow-hidden px-4 pt-3 pb-4">
        {entries.length === 0 ? (
          <div className="flex flex-1 flex-col items-center justify-center text-center">
            <Download className="mb-3 h-9 w-9 text-[#5C5C5C]" strokeWidth={1.5} />
            <p className="text-[15px] font-medium text-[#F5F5F5]">No downloads yet</p>
            <p className="mt-1 text-[13px] text-[#8A8A8A]">
              Files you download will show up here
            </p>
          </div>
        ) : (
          <div className="flex-1 space-y-2 overflow-y-auto pr-0.5">
            {entries.map((entry) => {
              const statusText =
                entry.status === 'completed'
                  ? `Completed · ${formatBytes(entry.size)} · ${formatAge(entry.timestamp)}`
                  : entry.status === 'running'
                    ? `Downloading${entry.progress !== undefined ? ` · ${entry.progress}%` : ''}`
                    : `Failed${entry.error ? ` (${entry.error})` : ''}`;

              return (
                <div
                  key={entry.id}
                  className="mb-row flex items-center gap-3 rounded-xl px-3.5 py-3"
                >
                  <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-white/[0.06] text-[#8A8A8A]">
                    <FileText className="h-4 w-4" strokeWidth={1.8} />
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="truncate text-[14px] font-medium text-white">
                      {entry.name}
                    </div>
                    <div
                      className={`mt-0.5 text-[12px] tabular-nums ${
                        entry.status === 'failed' ? 'text-[#FF6B6B]' : 'text-[#8A8A8A]'
                      }`}
                    >
                      {statusText}
                    </div>
                  </div>
                  <div className="flex shrink-0 items-center gap-1">
                    {entry.status === 'running' && onCancel ? (
                      <button
                        type="button"
                        onClick={() => onCancel(entry.id)}
                        aria-label="Cancel download"
                        title="Cancel download"
                        className="flex h-8 w-8 items-center justify-center rounded-full text-[#FF6B6B] hover:bg-[#FF6B6B]/15"
                      >
                        <X className="h-4 w-4" strokeWidth={2} />
                      </button>
                    ) : (
                      <button
                        type="button"
                        onClick={() => onDownloadAgain(entry.url, entry.name)}
                        aria-label="Download again"
                        title="Download again"
                        className="flex h-8 w-8 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.08] hover:text-white"
                      >
                        <Download className="h-4 w-4" strokeWidth={1.8} />
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => onCopyUrl(entry.url)}
                      aria-label="Copy URL"
                      title="Copy URL"
                      className="flex h-8 w-8 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.08] hover:text-white"
                    >
                      <Copy className="h-4 w-4" strokeWidth={1.8} />
                    </button>
                    <button
                      type="button"
                      onClick={() => onDelete(entry.id)}
                      aria-label="Remove record"
                      title="Remove record"
                      className="flex h-8 w-8 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-[#FF6B6B]/10 hover:text-[#FF6B6B]"
                    >
                      <Trash2 className="h-4 w-4" strokeWidth={1.8} />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};
