import React from 'react';
import { Monitor, ShieldOff, KeyRound, X } from 'lucide-react';

interface SiteExceptionsModalProps {
  open: boolean;
  onClose: () => void;
  desktopHosts: string[];
  disabledHosts: string[];
  vaultNeverSaveHosts: string[];
  onRemoveDesktopHost: (host: string) => void;
  onRemoveDisabledHost: (host: string) => void;
  onRemoveNeverSaveHost: (host: string) => void;
  onResetAll: () => void;
}

export const SiteExceptionsModal: React.FC<SiteExceptionsModalProps> = ({
  open,
  onClose,
  desktopHosts,
  disabledHosts,
  vaultNeverSaveHosts,
  onRemoveDesktopHost,
  onRemoveDisabledHost,
  onRemoveNeverSaveHost,
  onResetAll,
}) => {
  if (!open) return null;

  const totalCount = desktopHosts.length + disabledHosts.length + vaultNeverSaveHosts.length;

  const renderGroup = (
    title: string,
    icon: React.ReactNode,
    hosts: string[],
    emptyLabel: string,
    onRemove: (host: string) => void
  ) => (
    <section>
      <div className="mb-2 flex items-center gap-2">
        <span className="text-[#8A8A8A]">{icon}</span>
        <h3 className="text-[13px] font-semibold text-white">{title}</h3>
        <span className="ml-auto text-[11px] tabular-nums text-[#8A8A8A]">{hosts.length}</span>
      </div>
      {hosts.length === 0 ? (
        <p className="rounded-xl border border-white/[0.06] bg-white/[0.02] px-3.5 py-2.5 text-[12px] text-[#5C5C5C]">
          {emptyLabel}
        </p>
      ) : (
        <div className="space-y-1.5">
          {hosts.map((h) => (
            <div
              key={h}
              className="mb-row flex items-center justify-between gap-3 rounded-xl px-3.5 py-2"
            >
              <span className="truncate font-mono text-[12px] text-[#E5E5E5]">{h}</span>
              <button
                type="button"
                onClick={() => onRemove(h)}
                aria-label={`Remove ${h}`}
                className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.1] hover:text-white"
              >
                <X className="h-3.5 w-3.5" strokeWidth={2} />
              </button>
            </div>
          ))}
        </div>
      )}
    </section>
  );

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-xs"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="Site exceptions"
    >
      <div
        className="mb-popup flex max-h-[82vh] w-full max-w-md flex-col overflow-hidden rounded-2xl shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-white/[0.08] px-5 py-3.5">
          <div>
            <h2 className="text-[16px] font-semibold text-white">Site exceptions</h2>
            <p className="mt-0.5 text-[12px] tabular-nums text-[#8A8A8A]">
              {totalCount} saved site override{totalCount === 1 ? '' : 's'}
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.08] hover:text-white"
          >
            <X className="h-[18px] w-[18px]" strokeWidth={2} />
          </button>
        </div>

        <div className="flex-1 space-y-5 overflow-y-auto px-5 py-4">
          {renderGroup(
            'Blocking disabled',
            <ShieldOff className="h-3.5 w-3.5" />,
            disabledHosts,
            'Ad blocking is enabled on all sites.',
            onRemoveDisabledHost
          )}
          {renderGroup(
            'Desktop site mode',
            <Monitor className="h-3.5 w-3.5" />,
            desktopHosts,
            'No sites forced to desktop layout.',
            onRemoveDesktopHost
          )}
          {renderGroup(
            'Never save passwords',
            <KeyRound className="h-3.5 w-3.5" />,
            vaultNeverSaveHosts,
            'Password prompts are allowed on all sites.',
            onRemoveNeverSaveHost
          )}
        </div>

        <div className="flex items-center justify-between border-t border-white/[0.08] px-5 py-3">
          <button
            type="button"
            disabled={totalCount === 0}
            onClick={onResetAll}
            className="rounded-lg px-3 py-2 text-[13px] font-medium text-[#FF6B6B] hover:bg-[#FF6B6B]/10 disabled:opacity-35"
          >
            Reset all
          </button>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg bg-white/[0.08] px-4 py-2 text-[13px] font-medium text-white hover:bg-white/[0.14]"
          >
            Done
          </button>
        </div>
      </div>
    </div>
  );
};
