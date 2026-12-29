import React, { useEffect, useState } from 'react';
import { X } from 'lucide-react';

interface FreezeSettingsModalProps {
  open: boolean;
  fgMinutes: number;
  bgMinutes: number;
  onClose: () => void;
  onSave: (fg: number, bg: number) => void;
}

const OPTIONS = [
  { label: '1 min', value: 1 },
  { label: '2 min', value: 2 },
  { label: '5 min', value: 5 },
  { label: '10 min', value: 10 },
  { label: '30 min', value: 30 },
  { label: 'Never', value: 0 },
];

export const FreezeSettingsModal: React.FC<FreezeSettingsModalProps> = ({
  open,
  fgMinutes,
  bgMinutes,
  onClose,
  onSave,
}) => {
  const [fg, setFg] = useState(fgMinutes);
  const [bg, setBg] = useState(bgMinutes);

  useEffect(() => {
    if (!open) return;
    setFg(fgMinutes);
    setBg(bgMinutes);
  }, [open, fgMinutes, bgMinutes]);

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="Auto-freeze tabs"
    >
      <div
        className="mb-popup w-full max-w-sm rounded-2xl shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-white/[0.08] px-5 py-3.5">
          <h2 className="text-[16px] font-semibold text-white">Auto-freeze tabs</h2>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="flex h-8 w-8 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.08] hover:text-white"
          >
            <X className="h-[18px] w-[18px]" strokeWidth={2} />
          </button>
        </div>

        <div className="space-y-5 px-5 py-4">
          <div>
            <label className="block text-[14px] font-semibold text-white">
              Inactive tabs (foreground)
            </label>
            <p className="mt-0.5 text-[12px] text-[#8A8A8A]">
              Non-active tabs not touched for this long are frozen to save CPU.
            </p>
            <select
              value={fg}
              onChange={(e) => setFg(Number(e.target.value))}
              className="mt-2 h-11 w-full rounded-xl border border-white/[0.12] bg-[#141414] px-3 text-[14px] text-white outline-none focus:border-[#4D6BFE]/60"
            >
              {OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-[14px] font-semibold text-white">
              All tabs (background)
            </label>
            <p className="mt-0.5 text-[12px] text-[#8A8A8A]">
              When the app is backgrounded, every tab older than this is frozen.
            </p>
            <select
              value={bg}
              onChange={(e) => setBg(Number(e.target.value))}
              className="mt-2 h-11 w-full rounded-xl border border-white/[0.12] bg-[#141414] px-3 text-[14px] text-white outline-none focus:border-[#4D6BFE]/60"
            >
              {OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>
        </div>

        <div className="flex justify-end gap-2 border-t border-white/[0.08] px-5 py-3">
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => {
              onSave(fg, bg);
              onClose();
            }}
            className="rounded-lg bg-[#4D6BFE] px-4 py-2 text-[13px] font-semibold text-white hover:bg-[#3D5BE0]"
          >
            Save
          </button>
        </div>
      </div>
    </div>
  );
};
