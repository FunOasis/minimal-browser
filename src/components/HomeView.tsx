import React, { useState } from 'react';
import { Search } from 'lucide-react';
import { normalizeUrlInput } from '../lib/scoring';

interface HomeViewProps {
  onNavigate: (url: string) => void;
}

export const HomeView: React.FC<HomeViewProps> = ({ onNavigate }) => {
  const [query, setQuery] = useState('');

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const v = query.trim();
    if (!v) return;
    if (/^[a-z][a-z0-9+.-]*:\/\//i.test(v)) {
      onNavigate(v);
      return;
    }
    onNavigate(normalizeUrlInput(v));
  };

  return (
    <div className="flex flex-1 flex-col items-center justify-center bg-black px-6 py-8">
      <div
        className="mb-11 select-none pl-[0.42em] text-[15px] font-semibold tracking-[0.42em] text-[#8A8A8A]"
        aria-label="Minimal Browser"
      >
        M<span className="text-[#4D6BFE]">&middot;</span>B
      </div>

      <div className="relative w-full max-w-[480px]">
        <form onSubmit={handleSubmit} autoComplete="off">
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search or type a URL"
            autoComplete="off"
            autoCapitalize="off"
            autoCorrect="off"
            spellCheck={false}
            className="mb-home-input h-[52px] w-full rounded-[26px] pl-5 pr-[54px] text-[15px] text-white placeholder-[#5C5C5C] outline-none"
          />
          <button
            type="submit"
            aria-label="Search"
            className="absolute right-1.5 top-1.5 flex h-10 w-10 items-center justify-center rounded-[20px] text-[#8A8A8A] transition-colors hover:bg-white/[0.06] hover:text-white focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#4D6BFE]"
          >
            <Search className="h-5 w-5" strokeWidth={2} />
          </button>
        </form>
      </div>
    </div>
  );
};
