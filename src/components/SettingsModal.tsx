import React from 'react';
import { X } from 'lucide-react';

interface SettingsModalProps {
  open: boolean;
  onClose: () => void;
  host: string | null;
  jsEnabled: boolean;
  isDesktop: boolean;
  isBlockingDisabled: boolean;
  onToggleJs: () => void;
  onToggleDesktop: () => void;
  onToggleSiteBlocking: () => void;
  onOpenCustomFilters: () => void;
  onOpenFreezeSettings: () => void;
  siteExceptionsCount?: number;
  onOpenSiteExceptions?: () => void;
  onExportBackup?: () => void;
  onImportBackup?: () => void;
  onResetSiteOverrides: () => void;
  onClearCache: () => void;
  onClearBrowserData: () => void;
  onOpenAbout: () => void;
}

export const SettingsModal: React.FC<SettingsModalProps> = ({
  open,
  onClose,
  host,
  jsEnabled,
  isDesktop,
  isBlockingDisabled,
  onToggleJs,
  onToggleDesktop,
  onToggleSiteBlocking,
  onOpenCustomFilters,
  onOpenFreezeSettings,
  siteExceptionsCount = 0,
  onOpenSiteExceptions,
  onExportBackup,
  onImportBackup,
  onResetSiteOverrides,
  onClearCache,
  onClearBrowserData,
  onOpenAbout,
}) => {
  if (!open) return null;

  const run = (fn: () => void) => {
    onClose();
    fn();
  };

  const rows: Array<{ label: string; onClick: () => void; dividerBefore?: boolean }> = [
    { label: `Toggle JavaScript: ${jsEnabled ? 'On' : 'Off'}`, onClick: onToggleJs },
  ];

  if (host) {
    rows.push(
      { label: `Desktop site: ${isDesktop ? 'On' : 'Off'}`, onClick: onToggleDesktop },
      {
        label: isBlockingDisabled
          ? 'Enable blocking on this site'
          : 'Disable blocking on this site',
        onClick: onToggleSiteBlocking,
      }
    );
  }

  rows.push(
    { label: 'Ad blocking', onClick: onOpenCustomFilters, dividerBefore: true },
    { label: 'Auto-freeze tabs', onClick: onOpenFreezeSettings },
    ...(onOpenSiteExceptions
      ? [
          {
            label:
              siteExceptionsCount > 0
                ? `Site exceptions (${siteExceptionsCount})`
                : 'Site exceptions',
            onClick: onOpenSiteExceptions,
          },
        ]
      : []),
    ...(onExportBackup
      ? [{ label: 'Export backup (JSON)', onClick: onExportBackup, dividerBefore: true }]
      : []),
    ...(onImportBackup ? [{ label: 'Import backup (JSON)', onClick: onImportBackup }] : []),
    { label: 'Reset all site settings', onClick: onResetSiteOverrides, dividerBefore: true },
    { label: 'Clear cache', onClick: onClearCache },
    { label: 'Clear browser data', onClick: onClearBrowserData },
    { label: 'About', onClick: onOpenAbout, dividerBefore: true }
  );

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="Settings"
    >
      <div
        className="mb-popup w-full max-w-sm overflow-hidden rounded-2xl shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-white/[0.08] px-5 py-3.5">
          <h2 className="text-[16px] font-semibold text-white">Settings</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.08] hover:text-white"
          >
            <X className="h-[18px] w-[18px]" strokeWidth={2} />
          </button>
        </div>

        <div className="py-1.5">
          {rows.map((row) => (
            <React.Fragment key={row.label}>
              {row.dividerBefore && <div className="my-1 border-t border-white/[0.08]" />}
              <button
                type="button"
                onClick={() => run(row.onClick)}
                className="flex w-full items-center px-5 py-3 text-left text-[14px] text-[#F5F5F5] transition-colors hover:bg-white/[0.07]"
              >
                {row.label}
              </button>
            </React.Fragment>
          ))}
        </div>

        <div className="flex justify-end border-t border-white/[0.08] px-4 py-2.5">
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
          >
            Cancel
          </button>
        </div>
      </div>
    </div>
  );
};
