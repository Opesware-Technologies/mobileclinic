/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Hospital Resource & Staff Roster Planner
 * Developed by Opes Health Systems
 */

import React, { useState, useEffect, useRef } from 'react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createWorkforceApi } from '../api/workforceApi';
import { createHospitalOperationsApi } from '../api/hospitalOperationsApi';
import { collectAll, toProblemInfo } from '../api/apiCommon';
import { HospitalResource, ResourceBooking, StaffShift } from '../types/index.ts';
import {
  Calendar,
  Clock,
  MapPin,
  Users,
  Plus,
  Package,
  Home,
  Truck,
  ChevronRight,
  CheckCircle2,
  X,
} from 'lucide-react';

export const ResourcePlanner: React.FC<{ language?: 'en' | 'fr' }> = ({ language = 'en' }) => {
  const fr = language === 'fr';
  const [offlineResources, setResources] = useState<HospitalResource[]>([]);
  const [offlineBookings, setBookings] = useState<ResourceBooking[]>([]);
  // api.hospital_operations ON => typed client; OFF => old offline path untouched. Shifts switch separately on api.workforce (below).
  const api = useModuleApi('hospital_operations', createHospitalOperationsApi);
  const resRead = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listHospitalResources({ cursor, limit: 200 }))).map((r): HospitalResource => ({
      id: r.id, name: r.name, category: r.category, description: r.description ?? '', status: r.status, location: r.location ?? '',
    })));
  const bookRead = useApiRead(api, async (a) =>
    (await collectAll((cursor) => a.listResourceBookings({ cursor, limit: 200 }))).map((b): ResourceBooking => ({
      id: b.id, resourceId: b.resourceId, purpose: b.purpose, patientId: b.patientId ?? undefined, startTime: b.startTime,
      endTime: b.endTime, bookedBy: b.bookedBy ?? '', status: b.status,
    })));
  // api.workforce ON => shifts and the staff picker come from the server (userId is the real staff-employee id). OFF => offline, unchanged.
  const workforce = useModuleApi('workforce', createWorkforceApi);
  const staffRead = useApiRead(workforce, async (a) =>
    (await collectAll((cursor) => a.listStaffEmployees({ cursor, limit: 200 }))).filter((e) => e.status !== 'offboarded'));
  const shiftRead = useApiRead(workforce, async (a) =>
    (await collectAll((cursor) => a.listStaffShifts({ cursor, limit: 200 }))).map((x): StaffShift => ({
      id: x.id, userId: x.userId, userName: x.userName, startTime: x.startTime, endTime: x.endTime, role: x.role, assignedArea: x.assignedArea, status: x.status,
    })));
  const shiftWrite = useIdempotentWrite();
  const [shiftStaffId, setShiftStaffId] = useState('');
  const resources = resRead.items ?? offlineResources;
  const bookings = bookRead.items ?? offlineBookings;
  const readError = resRead.loadError ?? bookRead.loadError ?? shiftRead.loadError;
  const idemWrite = useIdempotentWrite();
  const pendingSlot = useRef<{ fp: string; start: string; end: string } | null>(null);
  const [writeError, setWriteError] = useState<string | null>(null);
  const [offlineShifts, setShifts] = useState<StaffShift[]>([]);
  const shifts = shiftRead.items ?? offlineShifts;
  const [activeTab, setActiveTab] = useState<'rooms' | 'equipment' | 'roster'>('rooms');

  // Booking Modal State
  const [bookingResource, setBookingResource] = useState<HospitalResource | null>(null);
  const [bookingPurpose, setBookingPurpose] = useState('Emergency Surgical Preparation');
  const [bookingDurationHours, setBookingDurationHours] = useState(2);

  // Staff Shift Modal State
  const [showShiftModal, setShowShiftModal] = useState(false);
  const [shiftUserName, setShiftUserName] = useState('Dr. Nadine Nkeng, MD');
  const [shiftRole, setShiftRole] = useState('Attending Physician');
  const [shiftArea, setShiftArea] = useState('Emergency & Triage Unit');
  const [shiftDurationHours, setShiftDurationHours] = useState(8);
  const [feedbackBanner, setFeedbackBanner] = useState<string | null>(null);

  useEffect(() => {
    setResources(offlineDb.getResources());
    setBookings(offlineDb.getBookings());
    setShifts(offlineDb.getStaffShifts());
  }, []);

  const getCategoryIcon = (category: string) => {
    switch (category) {
      case 'room':
        return <Home className="h-4 w-4" />;
      case 'equipment':
        return <Package className="h-4 w-4" />;
      case 'vehicle':
        return <Truck className="h-4 w-4" />;
      default:
        return <Package className="h-4 w-4" />;
    }
  };

  const filteredResources = resources.filter((r) => {
    if (activeTab === 'rooms') return r.category === 'room';
    if (activeTab === 'equipment') return r.category === 'equipment' || r.category === 'vehicle';
    return false;
  });

  const handleConfirmBooking = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!bookingResource) return;

    if (api) {
      // Retrying the same booking reuses both the Idempotency-Key and the same slot, so a lost response can never double-book.
      const fp = `${bookingResource.id}|${bookingPurpose}|${bookingDurationHours}`;
      if (!pendingSlot.current || pendingSlot.current.fp !== fp) {
        const st = new Date();
        pendingSlot.current = { fp, start: st.toISOString(), end: new Date(st.getTime() + bookingDurationHours * 3600000).toISOString() };
      }
      const input = { resourceId: bookingResource.id, purpose: bookingPurpose, startTime: pendingSlot.current.start, endTime: pendingSlot.current.end };
      try {
        setWriteError(null);
        await idemWrite(input, (key) => api.bookResource(input, key));
        pendingSlot.current = null;
        bookRead.reload();
        setFeedbackBanner(`Reserved ${bookingResource.name} for "${bookingPurpose}" (${bookingDurationHours}h).`);
        setBookingResource(null);
        setTimeout(() => setFeedbackBanner(null), 4000);
      } catch (err) {
        const info = toProblemInfo(err);
        // 409 = the slot overlaps an existing booking: say so, never silently pick another slot or write offline.
        setWriteError(info.kind === 'conflict' ? `Double booking refused: ${info.message}` : info.message);
      }
      return;
    }

    const currentUser = offlineDb.getCurrentUser();
    const start = new Date();
    const end = new Date(start.getTime() + bookingDurationHours * 3600000);

    offlineDb.bookResource({
      resourceId: bookingResource.id,
      bookedBy: currentUser?.fullName || 'Dr. Kwame Mensah, MD',
      startTime: start.toISOString(),
      endTime: end.toISOString(),
      purpose: bookingPurpose,
    });

    setBookings(offlineDb.getBookings());
    setFeedbackBanner(`Reserved ${bookingResource.name} for "${bookingPurpose}" (${bookingDurationHours}h).`);
    setBookingResource(null);
    setTimeout(() => setFeedbackBanner(null), 4000);
  };

  const handleCreateShift = async (e: React.FormEvent) => {
    e.preventDefault();
    if (workforce) {
      const staff = (staffRead.items ?? []).find((x) => x.id === shiftStaffId);
      if (!staff) { setWriteError(fr ? 'Choisissez un membre du personnel dans la liste du serveur.' : 'Pick a staff member from the server list.'); return; }
      const start = new Date();
      const input = { userId: staff.id, userName: staff.fullName, role: shiftRole, assignedArea: shiftArea, startTime: start.toISOString(), endTime: new Date(start.getTime() + shiftDurationHours * 3600000).toISOString() };
      setWriteError(null);
      try {
        await shiftWrite({ ...input, startTime: '', endTime: '' }, (key) => workforce.scheduleStaffShift(input, key));
        setShowShiftModal(false);
        shiftRead.reload();
        setFeedbackBanner(fr ? `Garde de ${shiftDurationHours} h planifiée pour ${staff.fullName}.` : `Scheduled ${shiftDurationHours}h shift for ${staff.fullName}.`);
        setTimeout(() => setFeedbackBanner(null), 4000);
      } catch (err) {
        setWriteError(`${fr ? 'Garde non enregistrée' : 'Shift was not saved'}: ${problemMessage(err)}`);
      }
      return;
    }
    if (!shiftUserName.trim()) return;

    const start = new Date();
    const end = new Date(start.getTime() + shiftDurationHours * 3600000);

    offlineDb.createShift({
      userId: `staff-${Date.now().toString().slice(-4)}`,
      userName: shiftUserName.trim(),
      role: shiftRole,
      assignedArea: shiftArea,
      startTime: start.toISOString(),
      endTime: end.toISOString(),
    });

    setShifts([...offlineDb.getStaffShifts()]);
    setShowShiftModal(false);
    setFeedbackBanner(`Scheduled ${shiftDurationHours}h shift for ${shiftUserName.trim()} in ${shiftArea}.`);
    setTimeout(() => setFeedbackBanner(null), 4000);
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900 dark:text-white">
            Resource & Fleet Scheduling
          </h1>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
            Coordinate surgical rooms, diagnostic equipment, mobile clinic vans, and 24-hour staff shifts
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2 self-start sm:self-auto">
          <button
            onClick={() => {
              setActiveTab('roster');
              setShowShiftModal(true);
            }}
            className="flex items-center gap-1.5 px-3.5 py-2 bg-slate-100 dark:bg-slate-800 hover:bg-slate-200 dark:hover:bg-slate-700 text-slate-800 dark:text-slate-200 border border-slate-200 dark:border-slate-700 rounded-xl text-xs font-bold transition-colors cursor-pointer"
          >
            <Users className="h-4 w-4 text-teal-600 dark:text-teal-400" />
            <span>Schedule Staff Shift</span>
          </button>
          <button
            onClick={() => setBookingResource(resources[0] || null)}
            className="flex items-center gap-1.5 px-4 py-2 bg-teal-700 hover:bg-teal-800 text-white rounded-xl text-xs font-bold transition-colors cursor-pointer"
          >
            <Plus className="h-4 w-4" />
            <span>New Resource Booking</span>
          </button>
        </div>
      </div>

      {readError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 text-xs font-bold">
          Could not load resources from the server: {readError}. Showing the offline copy.
        </div>
      )}
      {writeError && (
        <div role="alert" className="p-3 rounded-xl border border-rose-300 bg-rose-50 text-rose-900 text-xs font-bold">{writeError}</div>
      )}
      {feedbackBanner && (
        <div className="p-3.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/40 border border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-200 text-xs font-semibold flex items-center justify-between">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="h-4 w-4 text-emerald-600 shrink-0" />
            <span>{feedbackBanner}</span>
          </div>
          <button
            onClick={() => setFeedbackBanner(null)}
            className="text-emerald-700 dark:text-emerald-300 hover:underline text-[11px] cursor-pointer"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* Segmented Filter Tabs */}
      <div className="flex flex-wrap gap-1.5 p-1 bg-slate-100 dark:bg-slate-800/80 rounded-xl w-fit">
        <button
          onClick={() => setActiveTab('rooms')}
          className={`flex items-center gap-2 px-4 py-2 rounded-lg text-xs font-semibold transition-colors cursor-pointer ${
            activeTab === 'rooms'
              ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-2xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
          }`}
        >
          <Home className="h-4 w-4" />
          <span>Hospital Rooms ({resources.filter((r) => r.category === 'room').length})</span>
        </button>
        <button
          onClick={() => setActiveTab('equipment')}
          className={`flex items-center gap-2 px-4 py-2 rounded-lg text-xs font-semibold transition-colors cursor-pointer ${
            activeTab === 'equipment'
              ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-2xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
          }`}
        >
          <Package className="h-4 w-4" />
          <span>Equipment & Mobile Fleet ({resources.filter((r) => r.category !== 'room').length})</span>
        </button>
        <button
          onClick={() => setActiveTab('roster')}
          className={`flex items-center gap-2 px-4 py-2 rounded-lg text-xs font-semibold transition-colors cursor-pointer ${
            activeTab === 'roster'
              ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-2xs'
              : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
          }`}
        >
          <Users className="h-4 w-4" />
          <span>24h Staff Roster ({shifts.length})</span>
        </button>
      </div>

      {activeTab !== 'roster' ? (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          {/* Resource Grid */}
          <div className="lg:col-span-2 grid grid-cols-1 md:grid-cols-2 gap-4">
            {filteredResources.map((res) => (
              <div
                key={res.id}
                className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 flex flex-col justify-between"
              >
                <div>
                  <div className="flex items-start justify-between mb-3">
                    <div className="p-2.5 rounded-xl bg-teal-50 dark:bg-teal-950/60 text-teal-700 dark:text-teal-300">
                      {getCategoryIcon(res.category)}
                    </div>
                    <span
                      className={`text-xs font-semibold capitalize ${
                        res.status === 'available'
                          ? 'text-emerald-600 dark:text-emerald-400'
                          : res.status === 'maintenance'
                          ? 'text-amber-600 dark:text-amber-400'
                          : 'text-rose-600 dark:text-rose-400'
                      }`}
                    >
                      {res.status.replace('_', ' ')}
                    </span>
                  </div>
                  <h3 className="text-sm font-bold text-slate-900 dark:text-white mb-1">
                    {res.name}
                  </h3>
                  <p className="text-xs text-slate-600 dark:text-slate-400 mb-3 line-clamp-2">
                    {res.description}
                  </p>
                  <div className="flex items-center gap-1.5 text-xs text-slate-500 dark:text-slate-400 mb-4">
                    <MapPin className="h-3.5 w-3.5 shrink-0" />
                    <span>{res.location}</span>
                  </div>
                </div>

                <div className="pt-3.5 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between">
                  <div className="text-xs font-mono text-slate-500 dark:text-slate-400">
                    {bookings.filter((b) => b.resourceId === res.id && b.status === 'confirmed').length} Active Bookings
                  </div>
                  <button
                    onClick={() => setBookingResource(res)}
                    className="flex items-center gap-1 text-teal-700 dark:text-teal-400 text-xs font-bold hover:underline cursor-pointer"
                  >
                    <span>Book Slot</span>
                    <ChevronRight className="h-3.5 w-3.5" />
                  </button>
                </div>
              </div>
            ))}
          </div>

          {/* Current Bookings */}
          <div className="space-y-4">
            <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5">
              <h2 className="text-sm font-bold text-slate-900 dark:text-white mb-4 flex items-center gap-2">
                <Calendar className="h-4 w-4 text-teal-600 dark:text-teal-400" />
                Active Reservations ({bookings.length})
              </h2>
              <div className="space-y-3 max-h-96 overflow-y-auto pr-1">
                {bookings.map((book) => {
                  const res = resources.find((r) => r.id === book.resourceId);
                  return (
                    <div
                      key={book.id}
                      className="p-3.5 bg-slate-50 dark:bg-slate-800/60 rounded-xl border border-slate-200/70 dark:border-slate-800"
                    >
                      <div className="flex items-center justify-between mb-1">
                        <span className="text-[11px] font-bold text-teal-700 dark:text-teal-400">
                          {res?.name}
                        </span>
                        <CheckCircle2 className="h-3.5 w-3.5 text-emerald-500 shrink-0" />
                      </div>
                      <div className="font-bold text-slate-900 dark:text-white text-xs mb-1">
                        {book.purpose}
                      </div>
                      <div className="flex items-center gap-2 text-[11px] text-slate-500 dark:text-slate-400">
                        <span className="font-mono">
                          {new Date(book.startTime).toLocaleTimeString([], {
                            hour: '2-digit',
                            minute: '2-digit',
                          })}
                        </span>
                        <span>·</span>
                        <span className="truncate">{book.bookedBy}</span>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>
        </div>
      ) : (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden">
          <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div>
              <h2 className="text-sm font-bold text-slate-900 dark:text-white">
                Hospital Clinical Shift Roster (24h Window)
              </h2>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                On-duty and scheduled medical, nursing, and diagnostic staff across hospital units
              </p>
            </div>
            <button
              onClick={() => setShowShiftModal(true)}
              className="flex items-center gap-1.5 px-3.5 py-2 bg-teal-700 hover:bg-teal-800 text-white rounded-xl text-xs font-bold transition-colors cursor-pointer self-start sm:self-auto"
            >
              <Plus className="h-3.5 w-3.5" />
              <span>Add Clinical Shift</span>
            </button>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead className="bg-slate-50 dark:bg-slate-800/60 text-slate-500 dark:text-slate-400 text-[11px] font-semibold uppercase tracking-wider border-b border-slate-200 dark:border-slate-800">
                <tr>
                  <th className="px-6 py-3">Staff Member</th>
                  <th className="px-6 py-3">Role / Assignment</th>
                  <th className="px-6 py-3">Time Window</th>
                  <th className="px-6 py-3">Assigned Unit</th>
                  <th className="px-6 py-3 text-right">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-200/70 dark:divide-slate-800">
                {shifts.map((shift) => (
                  <tr key={shift.id} className="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors">
                    <td className="px-6 py-4">
                      <div className="flex items-center gap-3">
                        <div className="h-8 w-8 rounded-lg bg-teal-700 text-white flex items-center justify-center text-xs font-bold shrink-0">
                          {shift.userName
                            .split(' ')
                            .map((n) => n[0])
                            .join('')
                            .slice(0, 2)}
                        </div>
                        <div>
                          <div className="text-xs font-bold text-slate-900 dark:text-white">
                            {shift.userName}
                          </div>
                          <div className="text-[11px] font-mono text-slate-500 dark:text-slate-400">
                            ID: {shift.userId}
                          </div>
                        </div>
                      </div>
                    </td>
                    <td className="px-6 py-4 text-xs font-semibold text-slate-700 dark:text-slate-300">
                      {shift.role}
                    </td>
                    <td className="px-6 py-4 text-xs font-mono text-slate-600 dark:text-slate-400">
                      {new Date(shift.startTime).toLocaleTimeString([], {
                        hour: '2-digit',
                        minute: '2-digit',
                      })}{' '}
                      –{' '}
                      {new Date(shift.endTime).toLocaleTimeString([], {
                        hour: '2-digit',
                        minute: '2-digit',
                      })}
                    </td>
                    <td className="px-6 py-4 text-xs text-slate-600 dark:text-slate-400">
                      {shift.assignedArea}
                    </td>
                    <td className="px-6 py-4 text-right">
                      <span
                        className={`text-xs font-semibold capitalize px-2.5 py-1 rounded-lg border ${
                          shift.status === 'active'
                            ? 'bg-emerald-50 dark:bg-emerald-950/50 text-emerald-700 dark:text-emerald-300 border-emerald-200 dark:border-emerald-800'
                            : 'bg-teal-50 dark:bg-teal-950/50 text-teal-700 dark:text-teal-300 border-teal-200 dark:border-teal-800'
                        }`}
                      >
                        {shift.status}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Resource Booking Modal */}
      {bookingResource && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/70 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 w-full max-w-md rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xl relative">
            <button
              onClick={() => setBookingResource(null)}
              className="absolute top-4 right-4 p-1.5 text-slate-400 hover:text-slate-700 dark:hover:text-white rounded-lg cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>

            <h3 className="text-sm font-bold text-slate-900 dark:text-white mb-1">
              Reserve Hospital Resource
            </h3>
            <p className="text-xs text-slate-500 dark:text-slate-400 mb-4">
              {bookingResource.name} · {bookingResource.location}
            </p>

            <form onSubmit={handleConfirmBooking} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Select Resource
                </label>
                <select
                  value={bookingResource.id}
                  onChange={(e) => {
                    const found = resources.find((r) => r.id === e.target.value);
                    if (found) setBookingResource(found);
                  }}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-semibold text-slate-900 dark:text-white outline-none"
                >
                  {resources.map((r) => (
                    <option key={r.id} value={r.id}>
                      {r.name} ({r.location})
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Clinical Purpose / Procedure
                </label>
                <input
                  type="text"
                  required
                  value={bookingPurpose}
                  onChange={(e) => setBookingPurpose(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Duration (Hours)
                </label>
                <input
                  type="number"
                  min={1}
                  max={24}
                  required
                  value={bookingDurationHours}
                  onChange={(e) => setBookingDurationHours(Number(e.target.value))}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white outline-none"
                />
              </div>

              <div className="flex items-center justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setBookingResource(null)}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                >
                  Confirm Reservation
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Schedule Staff Shift Modal */}
      {showShiftModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/70 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 w-full max-w-md rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xl relative">
            <button
              onClick={() => setShowShiftModal(false)}
              className="absolute top-4 right-4 p-1.5 text-slate-400 hover:text-slate-700 dark:hover:text-white rounded-lg cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>

            <h3 className="text-sm font-bold text-slate-900 dark:text-white mb-1">
              Schedule 24h Clinical Shift
            </h3>
            <p className="text-xs text-slate-500 dark:text-slate-400 mb-4">
              Assign a clinician, nurse, or laboratory specialist to an active hospital unit
            </p>

            <form onSubmit={handleCreateShift} className="space-y-4">
              <div>
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Clinician / Staff Full Name *
                </label>
                {workforce ? (
                  <select
                    required
                    aria-label={fr ? 'Personnel' : 'Staff member'}
                    value={shiftStaffId}
                    onChange={(e) => setShiftStaffId(e.target.value)}
                    className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white outline-none"
                  >
                    <option value="">{fr ? '— Choisir —' : '— Select —'}</option>
                    {(staffRead.items ?? []).map((x) => <option key={x.id} value={x.id}>{x.fullName} ({x.employeeNumber})</option>)}
                  </select>
                ) : (
                  <input
                  type="text"
                  required
                  value={shiftUserName}
                  onChange={(e) => setShiftUserName(e.target.value)}
                  placeholder="e.g. Dr. Nadine Nkeng, MD"
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white outline-none"
                />
                )}
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Clinical Role
                </label>
                <select
                  value={shiftRole}
                  onChange={(e) => setShiftRole(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-semibold text-slate-900 dark:text-white outline-none"
                >
                  <option value="Attending Physician">Attending Physician</option>
                  <option value="Charge Nurse (RN)">Charge Nurse (RN)</option>
                  <option value="Obstetric Midwife">Obstetric Midwife</option>
                  <option value="Clinical Lab Scientist">Clinical Lab Scientist</option>
                  <option value="Chief Pharmacist">Chief Pharmacist</option>
                  <option value="Mobile Van Outreach Coordinator">Mobile Van Outreach Coordinator</option>
                </select>
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Assigned Hospital Unit / Ward
                </label>
                <select
                  value={shiftArea}
                  onChange={(e) => setShiftArea(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-semibold text-slate-900 dark:text-white outline-none"
                >
                  <option value="Emergency & Triage Unit">Emergency & Triage Unit</option>
                  <option value="General Medical Ward A">General Medical Ward A</option>
                  <option value="Maternity & ANC Ward">Maternity & ANC Ward</option>
                  <option value="Pediatric & ETAT Unit">Pediatric & ETAT Unit</option>
                  <option value="Central LIS & Radiology">Central LIS & Radiology</option>
                  <option value="Mobile Clinic Van #1 (Outreach)">Mobile Clinic Van #1 (Outreach)</option>
                </select>
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  Shift Duration (Hours)
                </label>
                <input
                  type="number"
                  min={4}
                  max={24}
                  required
                  value={shiftDurationHours}
                  onChange={(e) => setShiftDurationHours(Number(e.target.value))}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-mono text-slate-900 dark:text-white outline-none"
                />
              </div>

              <div className="flex items-center justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowShiftModal(false)}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                >
                  Publish Shift to Roster
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
