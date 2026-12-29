import React, { useMemo, useState } from 'react';
import {
  ArrowLeft,
  Eye,
  EyeOff,
  KeyRound,
  Lock,
  Plus,
  Search,
  ShieldCheck,
  Trash2,
  X,
} from 'lucide-react';
import { normalizeHostInput } from '../lib/scoring';
import type { VaultCredential } from '../lib/types';
import type { VaultStatus } from '../lib/vaultStore';

interface VaultViewProps {
  status: VaultStatus;
  hasLegacyData: boolean;
  credentials: VaultCredential[];
  neverSaveHosts: string[];
  onBack: () => void;
  onSetup: (passphrase: string) => Promise<boolean>;
  onUnlock: (passphrase: string) => Promise<boolean>;
  onLock: () => void;
  onResetVault: () => void;
  onRemoveNeverSaveHost: (host: string) => void;
  onSave: (host: string, username: string, password: string, previous?: VaultCredential) => Promise<void>;
  onRemove: (host: string, username: string) => Promise<void>;
  onClearAll: () => Promise<void>;
  onNotify: (msg: string, tone?: 'default' | 'danger' | 'success') => void;
}

export const VaultView: React.FC<VaultViewProps> = ({
  status,
  hasLegacyData,
  credentials,
  neverSaveHosts,
  onBack,
  onSetup,
  onUnlock,
  onLock,
  onResetVault,
  onRemoveNeverSaveHost,
  onSave,
  onRemove,
  onClearAll,
  onNotify,
}) => {
  const [query, setQuery] = useState('');
  const [editing, setEditing] = useState<VaultCredential | 'new' | null>(null);
  const [host, setHost] = useState('');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [showPass, setShowPass] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<VaultCredential | null>(null);
  const [confirmClear, setConfirmClear] = useState(false);
  const [confirmReset, setConfirmReset] = useState(false);

  // Setup & Unlock form state
  const [masterInput, setMasterInput] = useState('');
  const [masterConfirm, setMasterConfirm] = useState('');
  const [showMaster, setShowMaster] = useState(false);
  const [authError, setAuthError] = useState<string | null>(null);
  const [authBusy, setAuthBusy] = useState(false);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return credentials;
    return credentials.filter(
      (c) => c.host.toLowerCase().includes(q) || c.username.toLowerCase().includes(q)
    );
  }, [credentials, query]);

  const openEditor = (cred?: VaultCredential) => {
    if (status !== 'unlocked') return;
    if (cred) {
      setEditing(cred);
      setHost(cred.host);
      setUsername(cred.username);
      setPassword(cred.password);
    } else {
      setEditing('new');
      setHost('');
      setUsername('');
      setPassword('');
    }
    setShowPass(false);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const rawHost = host.trim();
    const u = username.trim();
    const p = password;
    if (!rawHost || !u || !p) {
      onNotify('All fields are required', 'danger');
      return;
    }
    const clean = normalizeHostInput(rawHost);
    if (!clean || !clean.includes('.')) {
      onNotify('Enter a valid site name', 'danger');
      return;
    }
    const prev = editing && editing !== 'new' ? editing : undefined;
    await onSave(clean, u, p, prev);
    setEditing(null);
    onNotify('Password saved', 'success');
  };

  const handleSetupSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setAuthError(null);
    if (masterInput.length < 8) {
      setAuthError('Passphrase must be at least 8 characters.');
      return;
    }
    if (masterInput !== masterConfirm) {
      setAuthError('Passphrases do not match.');
      return;
    }
    setAuthBusy(true);
    try {
      const ok = await onSetup(masterInput);
      if (ok) {
        setMasterInput('');
        setMasterConfirm('');
        setShowMaster(false);
        onNotify(hasLegacyData ? 'Vault upgraded and unlocked' : 'Vault created', 'success');
      } else {
        setAuthError('Could not initialize the vault.');
      }
    } finally {
      setAuthBusy(false);
    }
  };

  const handleUnlockSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setAuthError(null);
    if (!masterInput) {
      setAuthError('Enter your master passphrase.');
      return;
    }
    setAuthBusy(true);
    try {
      const ok = await onUnlock(masterInput);
      if (ok) {
        setMasterInput('');
        setShowMaster(false);
        onNotify('Vault unlocked', 'success');
      } else {
        setAuthError('Incorrect passphrase. Saved passwords remain intact.');
      }
    } finally {
      setAuthBusy(false);
    }
  };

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
        <h1 className="flex-1 text-[17px] font-semibold tracking-tight">Saved passwords</h1>

        {status === 'unlocked' && (
          <>
            {credentials.length > 0 && (
              <button
                type="button"
                onClick={() => setConfirmClear(true)}
                className="whitespace-nowrap rounded-lg px-2.5 py-2 text-[13px] font-medium text-[#FF6B6B] hover:bg-[#FF6B6B]/10"
              >
                Clear all
              </button>
            )}
            <button
              type="button"
              onClick={() => {
                setEditing(null);
                setQuery('');
                onLock();
                onNotify('Vault locked');
              }}
              aria-label="Lock vault"
              title="Lock vault"
              className="mb-icon-glass flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-[#F5F5F5]"
            >
              <Lock className="h-[17px] w-[17px]" strokeWidth={2} />
            </button>
            <button
              type="button"
              onClick={() => openEditor()}
              aria-label="Add credential"
              className="mb-icon-glass flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-[#F5F5F5]"
            >
              <Plus className="h-[18px] w-[18px]" strokeWidth={2} />
            </button>
          </>
        )}
      </header>

      <div className="mx-auto flex w-full max-w-3xl flex-1 flex-col overflow-hidden px-4 pt-3 pb-4">
        {status === 'unavailable' && (
          <div className="flex flex-1 flex-col items-center justify-center px-2 text-center">
            <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-2xl bg-[#FF6B6B]/12 text-[#FF6B6B]">
              <Lock className="h-6 w-6" strokeWidth={1.8} />
            </div>
            <h2 className="text-[16px] font-semibold text-white">Vault unavailable</h2>
            <p className="mt-2 max-w-sm text-[13px] leading-relaxed text-[#8A8A8A]">
              Local encryption requires a secure browser context (HTTPS or localhost). Open Minimal Browser over HTTPS or localhost to use saved passwords.
            </p>
          </div>
        )}

        {status === 'setup' && (
          <div className="flex flex-1 items-center justify-center overflow-y-auto py-4">
            <form
              onSubmit={handleSetupSubmit}
              className="mb-popup w-full max-w-sm rounded-2xl p-5"
            >
              <div className="flex items-center gap-2.5">
                <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-[#4D6BFE]/15 text-[#4D6BFE]">
                  <ShieldCheck className="h-5 w-5" strokeWidth={2} />
                </div>
                <div>
                  <h2 className="text-[16px] font-semibold text-white">
                    {hasLegacyData ? 'Upgrade vault security' : 'Create master passphrase'}
                  </h2>
                  <p className="text-[12px] text-[#8A8A8A]">AES-256-GCM · Key stays in memory only</p>
                </div>
              </div>

              <p className="mt-3 text-[13px] leading-relaxed text-[#8A8A8A]">
                {hasLegacyData
                  ? 'Set a master passphrase to re-encrypt your previously saved passwords. It cannot be recovered if forgotten.'
                  : 'Choose a passphrase to encrypt passwords stored on this device. It cannot be recovered if forgotten.'}
              </p>

              <div className="mt-4 space-y-3">
                <div className="relative">
                  <input
                    type={showMaster ? 'text' : 'password'}
                    value={masterInput}
                    onChange={(e) => {
                      setMasterInput(e.target.value);
                      if (authError) setAuthError(null);
                    }}
                    placeholder="Master passphrase (min 8 chars)"
                    autoComplete="new-password"
                    className="w-full rounded-xl border border-white/[0.12] bg-white/[0.05] py-2.5 pl-3.5 pr-10 text-[14px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
                  />
                  <button
                    type="button"
                    onClick={() => setShowMaster((v) => !v)}
                    aria-label={showMaster ? 'Hide passphrase' : 'Show passphrase'}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded-full p-1 text-[#8A8A8A] hover:text-white"
                  >
                    {showMaster ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </button>
                </div>
                <input
                  type={showMaster ? 'text' : 'password'}
                  value={masterConfirm}
                  onChange={(e) => {
                    setMasterConfirm(e.target.value);
                    if (authError) setAuthError(null);
                  }}
                  placeholder="Confirm passphrase"
                  autoComplete="new-password"
                  className="w-full rounded-xl border border-white/[0.12] bg-white/[0.05] px-3.5 py-2.5 text-[14px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
                />
                {authError && (
                  <p className="text-[12px] text-[#FF6B6B]">{authError}</p>
                )}
              </div>

              <button
                type="submit"
                disabled={authBusy}
                className="mt-5 w-full rounded-xl bg-[#4D6BFE] py-2.5 text-[14px] font-semibold text-white hover:bg-[#3D5BE0] disabled:opacity-50"
              >
                {authBusy ? 'Encrypting…' : hasLegacyData ? 'Upgrade & Unlock' : 'Create Vault'}
              </button>
            </form>
          </div>
        )}

        {status === 'locked' && (
          <div className="flex flex-1 items-center justify-center overflow-y-auto py-4">
            <form
              onSubmit={handleUnlockSubmit}
              className="mb-popup w-full max-w-sm rounded-2xl p-5"
            >
              <div className="flex items-center gap-2.5">
                <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-[#4D6BFE]/15 text-[#4D6BFE]">
                  <Lock className="h-5 w-5" strokeWidth={2} />
                </div>
                <div>
                  <h2 className="text-[16px] font-semibold text-white">Vault is locked</h2>
                  <p className="text-[12px] text-[#8A8A8A]">Enter your master passphrase to unlock</p>
                </div>
              </div>

              <div className="mt-4 space-y-2.5">
                <div className="relative">
                  <input
                    type={showMaster ? 'text' : 'password'}
                    value={masterInput}
                    onChange={(e) => {
                      setMasterInput(e.target.value);
                      if (authError) setAuthError(null);
                    }}
                    placeholder="Master passphrase"
                    autoComplete="current-password"
                    autoFocus
                    className="w-full rounded-xl border border-white/[0.12] bg-white/[0.05] py-2.5 pl-3.5 pr-10 text-[14px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
                  />
                  <button
                    type="button"
                    onClick={() => setShowMaster((v) => !v)}
                    aria-label={showMaster ? 'Hide passphrase' : 'Show passphrase'}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 rounded-full p-1 text-[#8A8A8A] hover:text-white"
                  >
                    {showMaster ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                  </button>
                </div>
                {authError && (
                  <p className="text-[12px] text-[#FF6B6B]">{authError}</p>
                )}
              </div>

              <button
                type="submit"
                disabled={authBusy}
                className="mt-4 w-full rounded-xl bg-[#4D6BFE] py-2.5 text-[14px] font-semibold text-white hover:bg-[#3D5BE0] disabled:opacity-50"
              >
                {authBusy ? 'Unlocking…' : 'Unlock Vault'}
              </button>

              <button
                type="button"
                onClick={() => setConfirmReset(true)}
                className="mt-3 w-full rounded-lg py-2 text-[12px] font-medium text-[#8A8A8A] hover:bg-white/[0.05] hover:text-[#FF6B6B]"
              >
                Forgot passphrase? Reset vault
              </button>
            </form>
          </div>
        )}

        {status === 'unlocked' && (
          <>
            <div className="mb-url-bar mb-3 flex h-10 shrink-0 items-center rounded-[20px] px-3.5">
              <Search className="mr-2.5 h-4 w-4 shrink-0 text-[#8A8A8A]" strokeWidth={2} />
              <input
                type="text"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search saved passwords"
                className="h-full flex-1 bg-transparent text-[14px] text-white placeholder-[#5C5C5C] outline-none"
              />
            </div>

            <div className="flex-1 overflow-y-auto pr-0.5">
              {filtered.length === 0 ? (
                <div className="flex flex-col items-center justify-center py-16 text-center">
                  <KeyRound className="mb-3 h-9 w-9 text-[#5C5C5C]" strokeWidth={1.5} />
                  <p className="text-[15px] font-medium text-[#F5F5F5]">
                    {credentials.length === 0 ? 'No saved passwords' : 'No matches'}
                  </p>
                  {credentials.length === 0 && (
                    <p className="mt-1 text-[13px] text-[#8A8A8A]">
                      Encrypted locally with your master passphrase.
                    </p>
                  )}
                </div>
              ) : (
                <div className="space-y-2">
                  {filtered.map((cred) => (
                    <div
                      key={`${cred.host}|${cred.username}`}
                      className="mb-row flex items-center gap-3 rounded-xl px-3.5 py-3"
                    >
                      <button
                        type="button"
                        onClick={() => openEditor(cred)}
                        className="flex min-w-0 flex-1 items-center gap-3 text-left"
                      >
                        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[#4D6BFE]/15 text-[#4D6BFE]">
                          <KeyRound className="h-4 w-4" strokeWidth={2} />
                        </div>
                        <div className="min-w-0 flex-1">
                          <div className="truncate text-[14px] font-medium text-white">{cred.host}</div>
                          <div className="truncate text-[12px] text-[#8A8A8A]">{cred.username}</div>
                        </div>
                      </button>

                      <button
                        type="button"
                        onClick={() => setDeleteTarget(cred)}
                        aria-label="Remove credential"
                        className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-[#FF6B6B]/10 hover:text-[#FF6B6B]"
                      >
                        <Trash2 className="h-4 w-4" strokeWidth={2} />
                      </button>
                    </div>
                  ))}
                </div>
              )}

              {neverSaveHosts.length > 0 && (
                <section className="mt-6 border-t border-white/[0.08] pt-4">
                  <h2 className="mb-2.5 px-1 text-[12px] font-semibold uppercase tracking-wider text-[#8A8A8A]">
                    Never ask to save
                  </h2>
                  <div className="space-y-1.5">
                    {neverSaveHosts.map((site) => (
                      <div
                        key={site}
                        className="mb-row flex items-center justify-between gap-3 rounded-xl px-3.5 py-2.5"
                      >
                        <span className="truncate text-[13px] text-[#D4D4D4]">{site}</span>
                        <button
                          type="button"
                          onClick={() => {
                            onRemoveNeverSaveHost(site);
                            onNotify(`Removed ${site}`);
                          }}
                          aria-label={`Allow saving passwords for ${site}`}
                          className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-[#8A8A8A] hover:bg-white/[0.08] hover:text-white"
                        >
                          <X className="h-3.5 w-3.5" strokeWidth={2} />
                        </button>
                      </div>
                    ))}
                  </div>
                </section>
              )}
            </div>
          </>
        )}
      </div>

      {editing !== null && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
          onClick={() => setEditing(null)}
        >
          <form
            onSubmit={handleSubmit}
            className="mb-popup w-full max-w-sm rounded-2xl p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 className="text-[16px] font-semibold text-white">
              {editing === 'new' ? 'Add password' : 'Edit password'}
            </h2>
            <div className="mt-4 space-y-3">
              <input
                type="text"
                value={host}
                onChange={(e) => setHost(e.target.value)}
                placeholder="Site (example.com)"
                className="w-full rounded-xl border border-white/[0.12] bg-white/[0.05] px-3.5 py-2.5 text-[14px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
              />
              <input
                type="text"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                placeholder="Username or email"
                className="w-full rounded-xl border border-white/[0.12] bg-white/[0.05] px-3.5 py-2.5 text-[14px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
              />
              <input
                type={showPass ? 'text' : 'password'}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Password"
                className="w-full rounded-xl border border-white/[0.12] bg-white/[0.05] px-3.5 py-2.5 font-mono text-[14px] text-white placeholder-[#5C5C5C] outline-none focus:border-[#4D6BFE]/60"
              />
              <label className="flex cursor-pointer select-none items-center gap-2 text-[13px] text-[#8A8A8A]">
                <input
                  type="checkbox"
                  checked={showPass}
                  onChange={(e) => setShowPass(e.target.checked)}
                  className="h-4 w-4 rounded accent-[#4D6BFE]"
                />
                Show password
              </label>
            </div>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setEditing(null)}
                className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="rounded-lg bg-[#4D6BFE] px-4 py-2 text-[13px] font-semibold text-white hover:bg-[#3D5BE0]"
              >
                Save
              </button>
            </div>
          </form>
        </div>
      )}

      {deleteTarget && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
          onClick={() => setDeleteTarget(null)}
        >
          <div
            className="mb-popup w-full max-w-sm rounded-2xl p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 className="text-[16px] font-semibold text-white">Remove credential?</h2>
            <p className="mt-2 text-[14px] text-[#8A8A8A]">
              {deleteTarget.username} @ {deleteTarget.host}
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setDeleteTarget(null)}
                className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={async () => {
                  const target = deleteTarget;
                  setDeleteTarget(null);
                  await onRemove(target.host, target.username);
                  onNotify('Credential removed');
                }}
                className="rounded-lg bg-[#FF6B6B]/20 px-4 py-2 text-[13px] font-semibold text-[#FF6B6B] hover:bg-[#FF6B6B]/30"
              >
                Remove
              </button>
            </div>
          </div>
        </div>
      )}

      {confirmClear && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
          onClick={() => setConfirmClear(false)}
        >
          <div
            className="mb-popup w-full max-w-sm rounded-2xl p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 className="text-[16px] font-semibold text-white">Clear saved passwords?</h2>
            <p className="mt-2 text-[14px] text-[#8A8A8A]">
              All saved passwords will be removed. This cannot be undone.
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmClear(false)}
                className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={async () => {
                  setConfirmClear(false);
                  await onClearAll();
                }}
                className="rounded-lg bg-[#FF6B6B]/20 px-4 py-2 text-[13px] font-semibold text-[#FF6B6B] hover:bg-[#FF6B6B]/30"
              >
                Clear
              </button>
            </div>
          </div>
        </div>
      )}

      {confirmReset && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-xs"
          onClick={() => setConfirmReset(false)}
        >
          <div
            className="mb-popup w-full max-w-sm rounded-2xl p-5"
            onClick={(e) => e.stopPropagation()}
          >
            <h2 className="text-[16px] font-semibold text-white">Reset password vault?</h2>
            <p className="mt-2 text-[14px] text-[#8A8A8A]">
              This permanently erases all saved passwords on this device so you can set a new master passphrase.
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmReset(false)}
                className="rounded-lg px-4 py-2 text-[13px] font-medium text-[#8A8A8A] hover:bg-white/[0.06] hover:text-white"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  setConfirmReset(false);
                  setMasterInput('');
                  setMasterConfirm('');
                  setAuthError(null);
                  onResetVault();
                  onNotify('Vault reset');
                }}
                className="rounded-lg bg-[#FF6B6B]/20 px-4 py-2 text-[13px] font-semibold text-[#FF6B6B] hover:bg-[#FF6B6B]/30"
              >
                Erase & Reset
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
