import { useQuery } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { useApp } from '../AppProvider';
import { ApiProblem } from '../api/problem';
import type { PortalPatient } from '../api/types';
import { useI18n } from '../i18n';
import { Card, Empty, NotAvailable, ProblemView, QueryView, Segmented } from './components';
import { useState } from 'react';

/** The patient records linked to this login (a parent may hold several children's records). */
export function usePortalPatients() {
  const { ep } = useApp();
  return useQuery({ queryKey: ['portal', 'patients'], queryFn: ep.portalPatients });
}

export function PortalPatientPicker({ children }: { children: (p: PortalPatient) => ReactNode }) {
  const { t } = useI18n();
  const q = usePortalPatients();
  const [sel, setSel] = useState<string | null>(null);
  return (
    <QueryView q={q}>{(d) => {
      if (d.items.length === 0) return <Card><Empty text={t('noResults')} /></Card>;
      const cur = d.items.find((p) => p.id === sel) ?? d.items[0]!;
      return (
        <>
          {d.items.length > 1 ? <Segmented label={t('myPatients')} value={cur.id} onChange={setSel} options={d.items.map((p) => ({ value: p.id, label: p.fullName }))} /> : null}
          {children(cur)}
        </>
      );
    }}</QueryView>
  );
}

/** A portal list section. If the server does not offer the endpoint (404 without a problem type, or 501) it says so. */
export function PortalSection<T>({ title, queryKey, fetcher, render }: {
  title: string; queryKey: unknown[]; fetcher: () => Promise<{ items: T[] }>; render: (item: T) => ReactNode;
}) {
  const { t } = useI18n();
  const q = useQuery({ queryKey, queryFn: fetcher, retry: false });
  if (q.error instanceof ApiProblem && (q.error.status === 501 || (q.error.status === 404 && !q.error.problem.type))) return <NotAvailable what={title} />;
  if (q.error && q.data === undefined) return <ProblemView error={q.error} onRetry={() => q.refetch()} />;
  return (
    <Card title={title}>
      <QueryView q={q}>{(d) => (d.items ?? []).length === 0 ? <Empty text={t("noResults")} /> : <>{(d.items ?? []).map((x) => render(x))}</>}</QueryView>
    </Card>
  );
}
