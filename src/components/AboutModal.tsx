import React from 'react';

interface AboutModalProps {
  open: boolean;
  onClose: () => void;
  onOpenRepo: () => void;
}

export const AboutModal: React.FC<AboutModalProps> = ({ open, onClose, onOpenRepo }) => {
  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="About"
    >
      <div
        className="mb-popup w-full max-w-xs rounded-2xl px-6 pb-5 pt-7 text-center shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="pl-[0.32em] text-[16px] font-bold tracking-[0.32em] text-white">
          MINIMAL BROWSER
        </div>
        <p className="mt-3 text-[12px] text-[#8A8A8A]">
          Web Edition · React
        </p>
        <button
          type="button"
          onClick={() => {
            onClose();
            onOpenRepo();
          }}
          className="mt-5 rounded-lg px-3 py-1.5 text-[13px] font-bold tracking-[0.06em] text-[#4D6BFE] transition-colors hover:bg-[#4D6BFE]/10"
        >
          © P R S
        </button>
        <div className="mt-5 flex justify-end">
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg px-4 py-1.5 text-[13px] font-semibold text-white hover:bg-white/[0.08]"
          >
            OK
          </button>
        </div>
      </div>
    </div>
  );
};
