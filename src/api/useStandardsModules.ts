/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * The standards-pack modules whose api.<module> flag is ON for the caller's tenant (same shared flag read as the register modules).
 * OFF modules are absent, so nothing is listed for them and no request is ever sent to their endpoints.
 */
import { useEffect, useMemo, useState } from 'react';
import type { ModuleFlags } from './opesClient';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { STANDARDS_MODULES, type StandardsModuleDef } from './standardsApi';

export function enabledStandardsModules(flags: ModuleFlags | null | undefined): StandardsModuleDef[] {
  return flags ? STANDARDS_MODULES.filter((m) => flags[m.module] === true) : [];
}

export function useEnabledStandardsModules(): StandardsModuleDef[] {
  const [version, setVersion] = useState(getApiRuntimeVersion());
  const [flags, setFlags] = useState<ModuleFlags | null>(() => getApiRuntime()?.flags.peek() ?? null);
  useEffect(() => subscribeApiRuntime(() => setVersion(getApiRuntimeVersion())), []);
  useEffect(() => {
    const rt = getApiRuntime();
    if (!rt) { setFlags(null); return; }
    let live = true;
    void rt.flags.get().then((f) => { if (live) setFlags(f); });
    return () => { live = false; };
  }, [version]);
  return useMemo(() => enabledStandardsModules(flags), [flags]);
}
