import React, { useEffect, useRef } from 'react';

export interface OverflowMenuProps {
  open: boolean;
  onClose: () => void;
  anchorRef: React.RefObject<HTMLButtonElement | null>;
  tabCount: number;
  currentUrl: string;
  isBookmarked: boolean;
  onHome: () => void;
  onReload: () => void;
  onNewTab: () => void;
  onTabs: () => void;
  onFindInPage: () => void;
  readerAvailable?: boolean;
  readerActive?: boolean;
  onToggleReader?: () => void;
  onToggleBookmark: () => void;
  onHistory: () => void;
  onBookmarks: () => void;
  onVault: () => void;
  onDownloads: () => void;
  onSettings: () => void;
  onExit: () => void;
}

export const OverflowMenu: React.FC<OverflowMenuProps> = ({
  open,
  onClose,
  anchorRef,
  tabCount,
  currentUrl,
  isBookmarked,
  onHome,
  onReload,
  onNewTab,
  onTabs,
  onFindInPage,
  readerAvailable = false,
  readerActive = false,
  onToggleReader,
  onToggleBookmark,
  onHistory,
  onBookmarks,
  onVault,
  onDownloads,
  onSettings,
  onExit,
}) => {
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const handlePointer = (e: MouseEvent) => {
      const t = e.target as Node;
      if (menuRef.current?.contains(t)) return;
      if (anchorRef.current?.contains(t)) return;
      onClose();
    };
    const handleKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('mousedown', handlePointer);
    document.addEventListener('keydown', handleKey);
    return () => {
      document.removeEventListener('mousedown', handlePointer);
      document.removeEventListener('keydown', handleKey);
    };
  }, [open, onClose, anchorRef]);

  if (!open) return null;

  const canBookmark = Boolean(currentUrl && !currentUrl.startsWith('minimal://'));

  const run = (fn: () => void) => {
    onClose();
    fn();
  };

  const items: Array<{
    label: string;
    onClick: () => void;
    disabled?: boolean;
    danger?: boolean;
    dividerBefore?: boolean;
  }> = [
    { label: 'Home', onClick: onHome },
    { label: 'Reload', onClick: onReload },
    { label: 'New tab', onClick: onNewTab },
    { label: `Tabs (${tabCount})`, onClick: onTabs },
    { label: 'Find in page', onClick: onFindInPage, dividerBefore: true },
    ...(onToggleReader
      ? [
          {
            label: readerActive ? 'Exit reader mode' : 'Reader mode',
            onClick: onToggleReader,
            disabled: !readerAvailable && !readerActive,
          },
        ]
      : []),
    {
      label: isBookmarked ? 'Remove bookmark' : 'Bookmark this page',
      onClick: onToggleBookmark,
      disabled: !canBookmark,
    },
    { label: 'History', onClick: onHistory, dividerBefore: true },
    { label: 'Bookmarks', onClick: onBookmarks },
    { label: 'Saved passwords', onClick: onVault },
    { label: 'Downloads', onClick: onDownloads },
    { label: 'Settings', onClick: onSettings, dividerBefore: true },
    { label: 'Exit', onClick: onExit, danger: true },
  ];

  return (
    <div
      ref={menuRef}
      role="menu"
      className="mb-popup fixed right-2 top-[54px] z-50 w-56 overflow-hidden rounded-xl py-1.5 shadow-2xl shadow-black/80 sm:right-3"
    >
      {items.map((item) => (
        <React.Fragment key={item.label}>
          {item.dividerBefore && <div className="my-1 border-t border-white/[0.08]" />}
          <button
            type="button"
            role="menuitem"
            disabled={item.disabled}
            onClick={() => run(item.onClick)}
            className={`flex w-full items-center px-4 py-2.5 text-left text-[14px] transition-colors disabled:cursor-default disabled:opacity-35 ${
              item.danger
                ? 'font-medium text-[#FF6B6B] hover:bg-[#FF6B6B]/10'
                : 'text-[#F5F5F5] hover:bg-white/[0.07]'
            }`}
          >
            {item.label}
          </button>
        </React.Fragment>
      ))}
    </div>
  );
};
