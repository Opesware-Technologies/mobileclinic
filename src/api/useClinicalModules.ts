/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * The clinical form modules whose api.<module> flag is ON for the caller's own tenant AND that the caller's role may read (one GET of the
 * tenant flags, shared and cached by the runtime). OFF modules are absent, so nothing is listed for them and no request is ever sent to them.
 */
import { useEffect, useMemo, useState } from 'react';
import type { ModuleFlags } from './opesClient';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { CLINICAL_MODULES, canReadClinical, type ClinicalModuleDef } from './clinicalApi';

export function enabledClinicalModules(flags: ModuleFlags | null | undefined, role?: string): ClinicalModuleDef[] {
  return flags ? CLINICAL_MODULES.filter((m) => flags[m.module] === true && (role === undefined || canReadClinical(role, m))) : [];
}

export function useEnabledClinicalModules(role?: string): ClinicalModuleDef[] {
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
  return useMemo(() => enabledClinicalModules(flags, role), [flags, role]);
}
