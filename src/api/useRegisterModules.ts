/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * The register modules whose api.<module> flag is ON for the caller's own tenant (one GET of the tenant flags, shared and cached by the
 * runtime). OFF modules are absent, so nothing is listed for them and no request is ever sent to their endpoints.
 */
import { useEffect, useMemo, useState } from 'react';
import type { ModuleFlags } from './opesClient';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { REGISTER_MODULES, type RegisterModuleDef } from './registerApi';

export function enabledRegisterModules(flags: ModuleFlags | null | undefined): RegisterModuleDef[] {
  return flags ? REGISTER_MODULES.filter((m) => flags[m.module] === true) : [];
}

export function useEnabledRegisterModules(): RegisterModuleDef[] {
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
  return useMemo(() => enabledRegisterModules(flags), [flags]);
}
