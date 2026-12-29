import React, { useEffect, useState } from 'react';
import { Check, Plus, RefreshCw, Trash2, X } from 'lucide-react';
import { FILTER_PRESETS, type FilterPreset } from '../lib/filterPresets';
import { formatAge, formatBytes } from '../lib/scoring';
import type { BlocklistEntry, CosmeticEntry } from '../lib/types';

interface CustomFiltersModalProps {
  open: boolean;
  onClose: () => void;
  blocklistEntries: BlocklistEntry[];
  cosmeticEntries: CosmeticEntry[];
  customBlocklist: string;
  customFilters: string;
  autoRefreshHours: number;
  stats: {
    hosts: number;
    thirdPartyHosts?: number;
    allowHosts?: number;
    patterns: number;
    exceptions?: number;
    cosmetics: number;
  };
  saving: boolean;
  onSave: (data: {
    subscriptionUrls: string[];
    cosmeticUrls: string[];
    customBlocklist: string;
    customFilters: string;
    autoRefreshHours: number;
  }) => Promise<void>;
  onClearCustom: () => void;
  onRemoveBlocklist: (url: string) => void;
  onRemoveCosmetic: (url: string) => void;
  onRefreshAll?: () => Promise<void>;
}

const REFRESH_OPTIONS = [
  { value: 0, label: 'Manual only' },
  { value: 12, label: 'Every 12 hours' },
  { value: 24, label: 'Daily' },
  { value: 168, label: 'Weekly' },
];

export const CustomFiltersModal: React.FC<CustomFiltersModalProps> = ({
  open,
  onClose,
  blocklistEntries,
  cosmeticEntries,
  customBlocklist,
  customFilters,
  autoRefreshHours,
  stats,
  saving,
  onSave,
  onClearCustom,
  onRemoveBlocklist,
  onRemoveCosmetic,
  onRefreshAll,
}) => {
  const [subsText, setSubsText] = useState('');
  const [cosmeticsText, setCosmeticsText] = useState('');
  const [hostsText, setHostsText] = useState('');
  const [patternsText, setPatternsText] = useState('');
  const [refreshHours, setRefreshHours] = useState(autoRefreshHours);

  useEffect(() => {
    if (!open) return;
    setSubsText(blocklistEntries.map((e) => e.url).join('\n'));
    setCosmeticsText(cosmeticEntries.map((e) => e.url).join('\n'));
    setHostsText(customBlocklist);
    setPatternsText(customFilters);
    setRefreshHours(autoRefreshHours);
  }, [open, blocklistEntries, cosmeticEntries, customBlocklist, customFilters, autoRefreshHours]);

  if (!open) return null;

  const parseUrls = (raw: string): string[] =>
    raw
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter((l) => l.length > 0 && !l.startsWith('#') && !l.startsWith('!'));

  const activeBlockUrls = new Set(parseUrls(subsText));
  const activeCosmeticUrls = new Set(parseUrls(cosmeticsText));

  const togglePreset = (preset: FilterPreset) => {
    if (preset.kind === 'blocklist') {
      const next = new Set(parseUrls(subsText));
      if (next.has(preset.url)) next.delete(preset.url);
      else next.add(preset.url);
      setSubsText(Array.from(next).join('\n'));
    } else {
      const next = new Set(parseUrls(cosmeticsText));
      if (next.has(preset.url)) next.delete(preset.url);
      else next.add(preset.url);
      setCosmeticsText(Array.from(next).join('\n'));
    }
  };

  const handleSave = async () => {
    await onSave({
      subscriptionUrls: Array.from(new Set(parseUrls(subsText))),
      cosmeticUrls: Array.from(new Set(parseUrls(cosmeticsText))),
      customBlocklist: hostsText,
      customFilters: patternsText,
      autoRefreshHours: refreshHours,
    });
    onClose();
  };

  const summaryParts = [
    `${stats.hosts.toLocaleString()} hosts`,
    ...(stats.allowHosts ? [`${stats.allowHosts.toLocaleString()} allow`] : []),
    `${stats.patterns} patterns`,
    ...(stats.exceptions ? [`${stats.exceptions} exceptions`] : []),
    `${stats.cosmetics.toLocaleString()} cosmetic`,
  ];

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-xs"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="Ad blocking"
    >
      <div
        className="mb-popup flex max-h-[88vh] w-full max-w-xl flex-col overflow-hidden rounded-2xl shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-white/[0.08] px-5 py-3.5">
          <div>
            <h2 className="text-[16px] font-semibold text-white">Ad blocking</h2>
            <p className="mt-0.5 text-[12px] tabular-nums text-[#8A8A8A]">
              Active: {summaryParts.join(' · ')}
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
          {/* Curated Opt-In Presets */}
          <section>
            <div className="flex items-center justify-between">
              <h3 className="text-[14px] font-semibold text-white">Curated presets</h3>
              <span className="text-[11px] text-[#8A8A8A]">Opt-in · tap to toggle</span>
            </div>
            <div className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2">
              {FILTER_PRESETS.map((preset) => {
                const selected =
                  preset.kind === 'blocklist'
                    ? activeBlockUrls.has(preset.url)
                    : activeCosmeticUrls.has(preset.url);
                return (
                  <button
                    key={preset.id}
                    type="button"
                    onClick={() => togglePreset(preset)}
                    className={`flex items-start gap-2.5 rounded-xl border p-3 text-left transition-colors ${
                      selected
                        ? 'border-[#4D6BFE]/60 bg-[#4D6BFE]/12'
                        : 'border-white/[0.1] bg-white/[0.03] hover:bg-white/[0.06]'
                    }`}
                  >
                    <div
                      className={`mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-md ${
                        selected
                          ? 'bg-[#4D6BFE] text-white'
                          : 'border border-white/[0.2] text-[#8A8A8A]'
                      }`}
                    >
                      {selected ? <Check className="h-3 w-3" strokeWidth={3} /> : <Plus className="h-3 w-3" strokeWidth={2.5} />}
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-1.5">
                        <span className="truncate text-[13px] font-medium text-white">
                          {preset.name}
                        </span>
                      </div>
                      <p className="mt-0.5 line-clamp-2 text-[11px] leading-snug text-[#8A8A8A]">
                        {preset.description}
                      </p>
                      <span className="mt-1 inline-block text-[10px] font-medium uppercase tracking-wider text-[#8A8A8A]">
                        {preset.kind}
                      </span>
                    </div>
                  </button>
                );
              })}
            </div>
          </section>

          {/* Auto-refresh schedule */}
          <section className="flex items-center justify-between gap-3 rounded-xl border border-white/[0.08] bg-white/[0.03] px-3.5 py-2.5">
            <div>
              <h3 className="text-[13px] font-semibold text-white">Auto-refresh lists</h3>
              <p className="text-[11px] text-[#8A8A8A]">
                Uses conditional checks so unchanged lists aren’t re-downloaded.
              </p>
            </div>
            <select
              value={refreshHours}
              onChange={(e) => setRefreshHours(Number(e.target.value))}
              aria-label="Auto-refresh interval"
              className="rounded-lg border border-white/[0.15] bg-[#141416] px-2.5 py-1.5 text-[12px] font-medium text-white outline-none focus:border-[#4D6BFE]"
            >
              {REFRESH_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </section>

          {/* Host Subscriptions */}
          <section>
            <label className="block text-[14px] font-semibold text-white">
              Subscription URLs
            </label>
            <p className="mt-0.5 text-[12px] text-[#8A8A8A]">
              One URL per line. Supports hosts-file, ABP ||domain^, @@ allowlists, and $third-party / $domain= rules. Cosmetic lines are skipped automatically.
            </p>
            <textarea
              value={subsText}
              onChange={(e) => setSubsText(e.target.value)}
              rows={2}
              placeholder="https://example.com/list.txt"
              spellCheck={false}
              className="mt-2 w-full rounded-xl border border-white/[0.12] bg-white/[0.04] p-3 font-mono text-[12px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
            />
          </section>

          {/* Blocklist Warehouse */}
          <section>
            <h3 className="text-[14px] font-semibold text-white">Warehouse</h3>
            {blocklistEntries.length === 0 ? (
              <p className="mt-1.5 text-[12px] text-[#8A8A8A]">
                No lists cached yet. Pick a preset or paste URLs above and press Save.
              </p>
            ) : (
              <div className="mt-2 space-y-2">
                {blocklistEntries.map((entry) => (
                  <div
                    key={entry.url}
                    className="mb-row flex items-center gap-3 rounded-xl px-3 py-2.5"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="truncate font-mono text-[12px] text-white">
                        {entry.url}
                      </div>
                      <div className="mt-0.5 text-[11px] tabular-nums text-[#8A8A8A]">
                        {entry.ok
                          ? `${entry.hostCount.toLocaleString()} rules · ${formatBytes(entry.byteSize)} · ${formatAge(entry.lastFetched)}`
                          : `Failed: ${entry.error || 'unknown'}`}
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => onRemoveBlocklist(entry.url)}
                      aria-label="Remove list"
                      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-[#FF6B6B]/10 hover:text-[#FF6B6B]"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </section>

          {/* Cosmetic Subscriptions */}
          <section>
            <label className="block text-[14px] font-semibold text-white">
              Cosmetic subscriptions
            </label>
            <p className="mt-0.5 text-[12px] text-[#8A8A8A]">
              EasyList-format lists (## and #@# rules) injected as a single CSS block per page. Cached with conditional headers.
            </p>
            <textarea
              value={cosmeticsText}
              onChange={(e) => setCosmeticsText(e.target.value)}
              rows={2}
              placeholder="https://easylist.to/easylist/easylist.txt"
              spellCheck={false}
              className="mt-2 w-full rounded-xl border border-white/[0.12] bg-white/[0.04] p-3 font-mono text-[12px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
            />
          </section>

          {/* Cosmetic Warehouse */}
          <section>
            <h3 className="text-[14px] font-semibold text-white">Cosmetic warehouse</h3>
            {cosmeticEntries.length === 0 ? (
              <p className="mt-1.5 text-[12px] text-[#8A8A8A]">No cosmetic lists cached.</p>
            ) : (
              <div className="mt-2 space-y-2">
                {cosmeticEntries.map((entry) => (
                  <div
                    key={entry.url}
                    className="mb-row flex items-center gap-3 rounded-xl px-3 py-2.5"
                  >
                    <div className="min-w-0 flex-1">
                      <div className="truncate font-mono text-[12px] text-white">
                        {entry.url}
                      </div>
                      <div className="mt-0.5 text-[11px] tabular-nums text-[#8A8A8A]">
                        {entry.ok
                          ? `${entry.ruleCount.toLocaleString()} rules · ${formatBytes(entry.byteSize)} · ${formatAge(entry.lastFetched)}`
                          : `Failed: ${entry.error || 'unknown'}`}
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => onRemoveCosmetic(entry.url)}
                      aria-label="Remove list"
                      className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-[#FF6B6B]/10 hover:text-[#FF6B6B]"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </section>

          {/* Custom Blocklist */}
          <section>
            <label className="block text-[14px] font-semibold text-white">
              Custom blocklist
            </label>
            <p className="mt-0.5 text-[12px] text-[#8A8A8A]">
              One hostname per line. Subdomains are blocked automatically.
            </p>
            <textarea
              value={hostsText}
              onChange={(e) => setHostsText(e.target.value)}
              rows={3}
              placeholder="doubleclick.net"
              spellCheck={false}
              className="mt-2 w-full rounded-xl border border-white/[0.12] bg-white/[0.04] p-3 font-mono text-[12px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
            />
          </section>

          {/* Custom URL patterns */}
          <section>
            <label className="block text-[14px] font-semibold text-white">
              Custom URL patterns & exceptions
            </label>
            <p className="mt-0.5 text-[12px] text-[#8A8A8A]">
              One URL substring per line. Prefix with @@ for exception rules. Example: /ads/ or @@trusted.example.com
            </p>
            <textarea
              value={patternsText}
              onChange={(e) => setPatternsText(e.target.value)}
              rows={3}
              placeholder="/ads/"
              spellCheck={false}
              className="mt-2 w-full rounded-xl border border-white/[0.12] bg-white/[0.04] p-3 font-mono text-[12px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
            />
          </section>
        </div>

        <div className="flex items-center justify-between gap-2 border-t border-white/[0.08] px-5 py-3">
          <div className="flex items-center gap-1">
            <button
              type="button"
              disabled={saving}
              onClick={() => {
                setHostsText('');
                setPatternsText('');
                onClearCustom();
              }}
              className="rounded-lg px-3 py-2 text-[13px] font-medium text-[#FF6B6B] hover:bg-[#FF6B6B]/10 disabled:opacity-40"
            >
              Clear
            </button>
            {onRefreshAll && (blocklistEntries.length > 0 || cosmeticEntries.length > 0) && (
              <button
                type="button"
                disabled={saving}
                onClick={() => void onRefreshAll()}
                className="flex items-center gap-1.5 rounded-lg px-3 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white disabled:opacity-40"
              >
                <RefreshCw className={`h-3.5 w-3.5 ${saving ? 'animate-spin' : ''}`} />
                Refresh all
              </button>
            )}
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={saving}
              onClick={handleSave}
              className="flex items-center gap-1.5 rounded-lg bg-[#4D6BFE] px-4 py-2 text-[13px] font-semibold text-white hover:bg-[#3D5BE0] disabled:opacity-60"
            >
              {saving && <RefreshCw className="h-3.5 w-3.5 animate-spin" />}
              {saving ? 'Fetching...' : 'Save'}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
