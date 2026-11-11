/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Hospital Resource & Staff Roster Planner
 * Developed by Opes Health Systems
 */

import React, { useState, useEffect } from 'react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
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

export const ResourcePlanner: React.FC = () => {
  const [resources, setResources] = useState<HospitalResource[]>([]);
  const [bookings, setBookings] = useState<ResourceBooking[]>([]);
  const [shifts, setShifts] = useState<StaffShift[]>([]);
  const [activeTab, setActiveTab] = useState<'rooms' | 'equipment' | 'roster'>('rooms');

  // Booking Modal State
  const [bookingResource, setBookingResource] = useState<HospitalResource | null>(null);
  const [bookingPurpose, setBookingPurpose] = useState('Emergency Surgical Preparation');
  const [bookingDurationHours, setBookingDurationHours] = useState(2);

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

  const handleConfirmBooking = (e: React.FormEvent) => {
    e.preventDefault();
    if (!bookingResource) return;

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
    setBookingResource(null);
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900 dark:text-white">
            Resource & Fleet Scheduling
          </h1>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
            Coordinate surgical rooms, diagnostic equipment, mobile clinic vans, and staff shifts
          </p>
        </div>
        <button
          onClick={() => setBookingResource(resources[0] || null)}
          className="flex items-center gap-1.5 px-4 py-2 bg-teal-700 hover:bg-teal-800 text-white rounded-xl text-xs font-bold transition-colors self-start sm:self-auto cursor-pointer"
        >
          <Plus className="h-4 w-4" />
          <span>New Resource Booking</span>
        </button>
      </div>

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
          <span>Hospital Rooms</span>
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
          <span>Equipment & Mobile Fleet</span>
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
          <span>24h Staff Roster</span>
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
          <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between">
            <h2 className="text-sm font-bold text-slate-900 dark:text-white">
              Hospital Clinical Shift Roster (24h Window)
            </h2>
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
                        className={`text-xs font-semibold capitalize ${
                          shift.status === 'active'
                            ? 'text-emerald-600 dark:text-emerald-400'
                            : 'text-teal-600 dark:text-teal-400'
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
    </div>
  );
};
