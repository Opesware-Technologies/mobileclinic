import React, { useMemo } from 'react';
import { Video, Calendar, Clock, User, MessageSquare, ChevronRight } from 'lucide-react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi, useApiRead } from '../api/moduleSource';
import { createRemoteConsultApi, toUiRemoteConsult } from '../api/remoteConsultApi';
import { RemoteConsultRequest } from '../types/index.ts';

interface TelehealthHistoryProps {
  patientId: string;
  language: string;
}

export const TelehealthHistory: React.FC<TelehealthHistoryProps> = ({ patientId }) => {
  // D222: api.outpatient_clinical ON => server consults for this patient; OFF (or failed read) => offline copy as before.
  const api = useModuleApi('outpatient_clinical', createRemoteConsultApi);
  const remote = useApiRead(api, async (a) =>
    (await a.listRemoteConsults({ patientId, limit: 200 })).items.filter((r) => r.patientId === patientId).map(toUiRemoteConsult));
  const consults = useMemo(() =>
    (remote.items ?? offlineDb.getRemoteConsultsByPatientId(patientId)).slice().sort((a, b) =>
      new Date(b.requestedAt).getTime() - new Date(a.requestedAt).getTime()
    ), [patientId, remote.items]);

  return (
    <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
      <div className="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
        <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
          <Video className="w-4 h-4 text-blue-600" />
          Telehealth History
        </h2>
        <span className="text-[10px] font-bold text-blue-600 dark:text-blue-400 px-1.5 py-0.5 rounded bg-blue-50 dark:bg-blue-950">
          {consults.length} Sessions
        </span>
      </div>
      
      {remote.loadError && (
        <div role="status" className="mx-5 my-2 p-2 rounded bg-amber-50 border border-amber-200 text-xs text-amber-900">
          Server telehealth history unavailable ({remote.loadError}). Showing the offline copy on this device.
        </div>
      )}
      <div className="divide-y divide-slate-100 dark:divide-slate-800">
        {consults.length > 0 ? (
          consults.map((rc) => (
            <div key={rc.id} className="p-4 hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors group">
              <div className="flex justify-between items-start mb-2">
                <div className="flex items-center gap-2">
                  <div className={`w-2 h-2 rounded-full ${rc.status === 'completed' ? 'bg-emerald-500' : 'bg-amber-500'}`} />
                  <span className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-tight">
                    {rc.status} Session
                  </span>
                </div>
                <div className="flex items-center gap-1 text-[10px] font-mono text-slate-400">
                  <Calendar className="w-3 h-3" />
                  {new Date(rc.requestedAt).toLocaleDateString()}
                </div>
              </div>
              
              <div className="grid grid-cols-2 gap-3 mb-3">
                <div className="flex items-center gap-1.5 text-[11px] text-slate-500">
                  <User className="w-3.5 h-3.5" />
                  <span>Dr. {rc.consultantName || 'Pending'}</span>
                </div>
                <div className="flex items-center gap-1.5 text-[11px] text-slate-500">
                  <Clock className="w-3.5 h-3.5" />
                  <span>{rc.priority.toUpperCase()} Priority</span>
                </div>
              </div>

              {rc.reason && (
                <div className="p-2.5 bg-slate-50 dark:bg-slate-800/60 rounded-lg border border-slate-100 dark:border-slate-800">
                  <div className="flex items-start gap-2">
                    <MessageSquare className="w-3.5 h-3.5 text-slate-400 mt-0.5" />
                    <p className="text-[11px] text-slate-600 dark:text-slate-300 italic leading-relaxed line-clamp-2">
                      "{rc.reason}"
                    </p>
                  </div>
                </div>
              )}
              
              {rc.status === 'completed' && (
                <div className="mt-3 flex items-center justify-end">
                  <button className="text-[10px] font-bold text-blue-600 dark:text-blue-400 uppercase tracking-widest flex items-center gap-1 hover:underline">
                    View Summary <ChevronRight className="w-3 h-3" />
                  </button>
                </div>
              )}
            </div>
          ))
        ) : (
          <div className="p-8 text-center">
            <Video className="w-8 h-8 text-slate-200 mx-auto mb-2" />
            <p className="text-xs text-slate-400 italic">No remote consultations recorded for this patient.</p>
          </div>
        )}
      </div>
      
      <div className="px-5 py-3 bg-slate-50 dark:bg-slate-800/50 border-t border-slate-100 dark:border-slate-800 text-[10px] font-medium text-slate-500 flex items-center justify-between">
        <div className="flex items-center gap-1.5">
          <div className="w-1.5 h-1.5 rounded-full bg-blue-500" />
          Real-time Sync Enabled
        </div>
        <span className="font-mono">SQLite: remote_consults</span>
      </div>
    </div>
  );
};
