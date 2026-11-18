/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Field Coverage Map & Geographic Clusters
 * 100% Offline Static SVG Coordinate Visualization for Cameroon Health Districts
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo, useRef } from 'react';
import {
  MapPin,
  Compass,
  Layers,
  Filter,
  Users,
  Stethoscope,
  Activity,
  Maximize2,
  Navigation,
  ShieldCheck,
  Building2,
  Download,
  Info,
} from 'lucide-react';
import { Language, TriageAcuity } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createHospitalOperationsApi } from '../api/hospitalOperationsApi';
import { collectAll } from '../api/apiCommon';

interface FieldCoverageMapProps {
  language: Language;
}

export const FieldCoverageMap: React.FC<FieldCoverageMapProps> = ({ language }) => {
  const clusters = useMemo(() => offlineDb.getCoverageClusters(), []);
  const [selectedRegion, setSelectedRegion] = useState<string>('all');
  const [selectedClusterId, setSelectedClusterId] = useState<string>('cluster-bonassama');
  const [showCoordinatesGrid, setShowCoordinatesGrid] = useState<boolean>(true);
  const [dispatchedClusters, setDispatchedClusters] = useState<Record<string, string>>({});
  const [dispatchBanner, setDispatchBanner] = useState<string | null>(null);

  const filteredClusters = useMemo(() => {
    if (selectedRegion === 'all') return clusters;
    return clusters.filter((c) => c.region.toLowerCase() === selectedRegion.toLowerCase());
  }, [clusters, selectedRegion]);

  const activeCluster = clusters.find((c) => c.id === selectedClusterId) || clusters[0];

  // D227: api.hospital_operations ON => the van is booked on the server (same vehicle rule, same 6-hour window, slot and
  // Idempotency-Key reused on retry; overlap refusals shown). OFF => offline path unchanged.
  const opsApi = useModuleApi('hospital_operations', createHospitalOperationsApi);
  const bookWrite = useIdempotentWrite();
  const pendingSlot = useRef<{ clusterId: string; start: string; end: string } | null>(null);
  const [dispatchError, setDispatchError] = useState<string | null>(null);

  const handleDispatchMobileVan = async () => {
    if (opsApi) {
      setDispatchError(null);
      try {
        const resources = await collectAll((cursor) => opsApi.listHospitalResources({ cursor, limit: 200 }));
        const van = resources.find((r) => r.category === 'vehicle') || resources[0];
        if (!van) { setDispatchError('No resource is registered on the server; nothing was booked.'); return; }
        if (!pendingSlot.current || pendingSlot.current.clusterId !== activeCluster.id) {
          const st = new Date();
          pendingSlot.current = { clusterId: activeCluster.id, start: st.toISOString(), end: new Date(st.getTime() + 6 * 3600000).toISOString() };
        }
        const input = { resourceId: van.id, purpose: `Mobile Outreach Deployment: ${activeCluster.village} (${activeCluster.healthDistrict})`, startTime: pendingSlot.current.start, endTime: pendingSlot.current.end };
        const booking = await bookWrite(input, (key) => opsApi.bookResource(input, key));
        pendingSlot.current = null;
        setDispatchedClusters((prev) => ({ ...prev, [activeCluster.id]: booking.id }));
        setDispatchBanner(`${van.name} booked for ${activeCluster.village} · booking ${booking.id}`);
        setTimeout(() => setDispatchBanner(null), 4500);
      } catch (e) {
        setDispatchError(`Van not booked: ${problemMessage(e)}`);
      }
      return;
    }
    const resources = offlineDb.getResources();
    const mobileVan = resources.find((r) => r.category === 'vehicle') || resources[0];
    const start = new Date();
    const end = new Date(start.getTime() + 6 * 3600000);

    if (mobileVan) {
      offlineDb.bookResource({
        resourceId: mobileVan.id,
        bookedBy: 'Dr. Kwame Mensah, MD (Outreach Command)',
        startTime: start.toISOString(),
        endTime: end.toISOString(),
        purpose: `Mobile Outreach Deployment: ${activeCluster.village} (${activeCluster.healthDistrict})`,
      });
    }

    const missionCode = `VAN-DEP-${Date.now().toString().slice(-4)}`;
    setDispatchedClusters((prev) => ({ ...prev, [activeCluster.id]: missionCode }));
    setDispatchBanner(
      `Mobile Clinic Unit #MC-04 dispatched to ${activeCluster.village} (${activeCluster.lat.toFixed(3)}°N, ${activeCluster.lng.toFixed(3)}°E) · Mission ID: ${missionCode}`
    );
    setTimeout(() => setDispatchBanner(null), 4500);
  };

  // Map coordinates projection helper:
  // Cameroon bounds: Lat ~2°N to 13°N, Lng ~8.5°E to 16.2°E
  // Normalized to SVG viewBox: 0, 0, 700, 600
  const projectCoords = (lat: number, lng: number) => {
    const minLat = 1.8;
    const maxLat = 13.2;
    const minLng = 8.4;
    const maxLng = 16.4;

    const x = ((lng - minLng) / (maxLng - minLng)) * 560 + 70;
    const y = (1 - (lat - minLat) / (maxLat - minLat)) * 500 + 50;
    return { x, y };
  };

  const totalPatientsInClusters = clusters.reduce((acc, c) => acc + c.patientCount, 0);
  const totalEncountersInClusters = clusters.reduce((acc, c) => acc + c.encounterCount, 0);

  return (
    <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 space-y-5 shadow-xs">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-4">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <Compass className="w-5 h-5 text-teal-600" />
              <span>Offline Field Coverage & Geographical Clusters Map</span>
            </h2>
            <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-teal-50 dark:bg-teal-950 text-teal-700 dark:text-teal-300 border border-teal-200 dark:border-teal-800 font-semibold">
              No Internet Required · SVG Engine
            </span>
          </div>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            Visualizes visited patient clusters, health district outreach sites, and GPS coordinate density across Cameroon
          </p>
        </div>

        {/* Region Filter */}
        <div className="flex items-center gap-2">
          <Filter className="w-3.5 h-3.5 text-slate-400" />
          <select
            value={selectedRegion}
            onChange={(e) => setSelectedRegion(e.target.value)}
            className="text-xs px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-medium focus:outline-none focus:ring-1 focus:ring-teal-500"
          >
            <option value="all">All Cameroon Regions ({clusters.length} Clusters)</option>
            <option value="Littoral">Littoral (Douala & Bonassama)</option>
            <option value="Centre">Centre (Yaoundé & Djoungolo)</option>
            <option value="Far North">Far North (Maroua & Kousseri)</option>
            <option value="South West">South West (Buea)</option>
            <option value="North West">North West (Bamenda)</option>
          </select>
        </div>
      </div>

      {dispatchError && (
        <div role="alert" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900">{dispatchError}</div>
      )}
      {dispatchBanner && (
        <div className="p-3.5 rounded-xl bg-teal-50 dark:bg-teal-950/60 border border-teal-200 dark:border-teal-800 text-teal-900 dark:text-teal-200 text-xs font-bold flex items-center justify-between">
          <span>{dispatchBanner}</span>
          <button
            type="button"
            onClick={() => setDispatchBanner(null)}
            className="text-[11px] underline cursor-pointer"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* KPI Stats Strip */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs font-mono">
        <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-800">
          <span className="text-[11px] text-slate-500 block">Outreach Clusters</span>
          <span className="text-base font-black text-slate-900 dark:text-white">
            {filteredClusters.length} visited zones
          </span>
        </div>
        <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-800">
          <span className="text-[11px] text-slate-500 block">Population Served</span>
          <span className="text-base font-black text-teal-700 dark:text-teal-400">
            {totalPatientsInClusters} registered patients
          </span>
        </div>
        <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-800">
          <span className="text-[11px] text-slate-500 block">Encounters Logged</span>
          <span className="text-base font-black text-slate-900 dark:text-white">
            {totalEncountersInClusters} mobile visits
          </span>
        </div>
        <div className="p-3 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-800">
          <span className="text-[11px] text-slate-500 block">Health Districts</span>
          <span className="text-base font-black text-slate-900 dark:text-white">
            5 Districts Active
          </span>
        </div>
      </div>

      {/* Main Map View & Detail Drawer Layout */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-start">
        {/* SVG Map Canvas */}
        <div className="lg:col-span-8 bg-slate-900 rounded-xl border border-slate-800 p-4 relative overflow-hidden shadow-inner flex flex-col items-center">
          {/* Top Map Controls */}
          <div className="w-full flex items-center justify-between text-[11px] font-mono text-slate-400 mb-2 pb-2 border-b border-slate-800">
            <div className="flex items-center gap-2">
              <Navigation className="w-3.5 h-3.5 text-teal-400" />
              <span>Cameroon National Health Projection (EPSG:4326 Approx)</span>
            </div>
            <button
              type="button"
              onClick={() => setShowCoordinatesGrid(!showCoordinatesGrid)}
              className="hover:text-white transition cursor-pointer text-[10px]"
            >
              {showCoordinatesGrid ? 'Hide Coordinate Grids' : 'Show Coordinate Grids'}
            </button>
          </div>

          <svg
            viewBox="0 0 700 600"
            className="w-full h-auto max-h-[460px] select-none"
            aria-label="Offline Field Coverage Map of Cameroon"
          >
            {/* Background Grid Lines */}
            {showCoordinatesGrid && (
              <g stroke="#1e293b" strokeWidth="1" strokeDasharray="3 3">
                {/* Horizontal Latitude lines */}
                <line x1="40" y1="100" x2="660" y2="100" />
                <line x1="40" y1="200" x2="660" y2="200" />
                <line x1="40" y1="300" x2="660" y2="300" />
                <line x1="40" y1="400" x2="660" y2="400" />
                <line x1="40" y1="500" x2="660" y2="500" />

                {/* Vertical Longitude lines */}
                <line x1="120" y1="30" x2="120" y2="570" />
                <line x1="240" y1="30" x2="240" y2="570" />
                <line x1="360" y1="30" x2="360" y2="570" />
                <line x1="480" y1="30" x2="480" y2="570" />
                <line x1="600" y1="30" x2="600" y2="570" />

                {/* Coordinates Labels */}
                <text x="45" y="95" fill="#64748b" fontSize="10" fontFamily="monospace">12°N</text>
                <text x="45" y="195" fill="#64748b" fontSize="10" fontFamily="monospace">10°N</text>
                <text x="45" y="295" fill="#64748b" fontSize="10" fontFamily="monospace">8°N</text>
                <text x="45" y="395" fill="#64748b" fontSize="10" fontFamily="monospace">6°N</text>
                <text x="45" y="495" fill="#64748b" fontSize="10" fontFamily="monospace">4°N</text>
                <text x="125" y="565" fill="#64748b" fontSize="10" fontFamily="monospace">9°E</text>
                <text x="245" y="565" fill="#64748b" fontSize="10" fontFamily="monospace">11°E</text>
                <text x="365" y="565" fill="#64748b" fontSize="10" fontFamily="monospace">13°E</text>
                <text x="485" y="565" fill="#64748b" fontSize="10" fontFamily="monospace">15°E</text>
              </g>
            )}

            {/* Stylized Vector Boundary of Cameroon */}
            <path
              d="M 480,50 
                 L 530,90 
                 L 490,170 
                 L 440,240 
                 L 480,310 
                 L 520,380 
                 L 490,470 
                 L 440,510 
                 L 350,540 
                 L 220,530 
                 L 160,490 
                 L 140,440 
                 L 120,400 
                 L 160,340 
                 L 220,290 
                 L 310,240 
                 L 410,160 
                 L 440,90 
                 Z"
              fill="#0f172a"
              stroke="#334155"
              strokeWidth="2.5"
              strokeLinejoin="round"
            />

            {/* Regional Divisions Light Boundaries */}
            <g stroke="#1e293b" strokeWidth="1.5">
              {/* Far North / North division */}
              <line x1="390" y1="180" x2="490" y2="180" />
              {/* North / Adamaoua division */}
              <line x1="330" y1="260" x2="460" y2="260" />
              {/* Adamaoua / Centre & East division */}
              <line x1="240" y1="360" x2="500" y2="360" />
              {/* Littoral / South West division */}
              <line x1="140" y1="420" x2="220" y2="440" />
              {/* Centre / Littoral division */}
              <line x1="210" y1="440" x2="280" y2="520" />
            </g>

            {/* Region Name Labels */}
            <g fill="#475569" fontSize="11" fontWeight="600" fontFamily="monospace" textAnchor="middle">
              <text x="460" y="130">EXTRÊME-NORD</text>
              <text x="400" y="220">NORD (Garoua)</text>
              <text x="350" y="310">ADAMAOUA</text>
              <text x="175" y="380">NORD-OUEST</text>
              <text x="145" y="440">SUD-OUEST</text>
              <text x="195" y="475">LITTORAL</text>
              <text x="290" y="460">CENTRE (Yaoundé)</text>
              <text x="430" y="440">EST (Bertoua)</text>
              <text x="300" y="525">SUD</text>
            </g>

            {/* Outreach Clusters & Pins */}
            {filteredClusters.map((cluster) => {
              const { x, y } = projectCoords(cluster.lat, cluster.lng);
              const isSelected = cluster.id === selectedClusterId;
              const radius = 14 + cluster.patientCount * 4;

              let fillColor = '#0d9488'; // teal (routine)
              let ringColor = 'rgba(13, 148, 136, 0.3)';
              if (cluster.primaryAcuity === 'emergency') {
                fillColor = '#e11d48'; // rose
                ringColor = 'rgba(225, 29, 72, 0.4)';
              } else if (cluster.primaryAcuity === 'urgent') {
                fillColor = '#d97706'; // amber
                ringColor = 'rgba(217, 119, 6, 0.4)';
              }

              return (
                <g
                  key={cluster.id}
                  onClick={() => setSelectedClusterId(cluster.id)}
                  className="cursor-pointer transition-transform duration-200"
                  style={{ transformOrigin: `${x}px ${y}px` }}
                >
                  {/* Outer Selection Ring (Zero-Glow / Static Precision Ring) */}
                  <circle
                    cx={x}
                    cy={y}
                    r={radius + 8}
                    fill={ringColor}
                    stroke={isSelected ? '#14b8a6' : 'none'}
                    strokeWidth={isSelected ? 1.5 : 0}
                  />

                  {/* Cluster Density Bubble */}
                  <circle
                    cx={x}
                    cy={y}
                    r={radius}
                    fill={fillColor}
                    stroke="#ffffff"
                    strokeWidth={isSelected ? 3 : 1.5}
                    opacity="0.9"
                  />

                  {/* Patient Count Label */}
                  <text
                    x={x}
                    y={y + 4}
                    fill="#ffffff"
                    fontSize="11"
                    fontWeight="bold"
                    fontFamily="monospace"
                    textAnchor="middle"
                  >
                    {cluster.patientCount}
                  </text>

                  {/* Community / Village Label Pill */}
                  <g transform={`translate(${x}, ${y - radius - 8})`}>
                    <rect
                      x="-55"
                      y="-16"
                      width="110"
                      height="18"
                      rx="4"
                      fill="#0f172a"
                      stroke={isSelected ? '#14b8a6' : '#334155'}
                      strokeWidth={isSelected ? 1.5 : 1}
                      opacity="0.95"
                    />
                    <text
                      x="0"
                      y="-4"
                      fill="#ffffff"
                      fontSize="9.5"
                      fontFamily="monospace"
                      fontWeight={isSelected ? 'bold' : 'normal'}
                      textAnchor="middle"
                    >
                      {cluster.village.split(' ')[0]} ({cluster.patientCount} pts)
                    </text>
                  </g>
                </g>
              );
            })}
          </svg>

          {/* Map Legend */}
          <div className="w-full flex flex-wrap items-center justify-between gap-2 pt-3 border-t border-slate-800 text-[11px] text-slate-400">
            <div className="flex items-center gap-3">
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-rose-600 inline-block" />
                <span>Emergency Acuity</span>
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-amber-600 inline-block" />
                <span>Urgent Acuity</span>
              </span>
              <span className="flex items-center gap-1.5">
                <span className="w-2.5 h-2.5 rounded-full bg-teal-600 inline-block" />
                <span>Routine Acuity</span>
              </span>
            </div>
            <span className="font-mono text-[10px] text-slate-500">
              Click any cluster node to inspect detailed health district telemetry
            </span>
          </div>
        </div>

        {/* Selected Cluster Detail Drawer */}
        <div className="lg:col-span-4 bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-slate-200 dark:border-slate-800 p-5 space-y-4">
          <div className="border-b border-slate-200 dark:border-slate-700 pb-3">
            <div className="flex items-center gap-2">
              <MapPin className="w-4 h-4 text-teal-600" />
              <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                {activeCluster.village}
              </h3>
            </div>
            <div className="text-xs text-slate-500 font-mono mt-0.5">
              {activeCluster.healthDistrict} · Région du {activeCluster.region}
            </div>
          </div>

          {/* Coordinates Card */}
          <div className="p-3 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 font-mono text-xs space-y-1">
            <span className="text-[11px] font-semibold text-slate-500 block uppercase tracking-wider">
              Field Coordinates & Elevation
            </span>
            <div className="flex items-center justify-between text-slate-800 dark:text-slate-200 font-bold">
              <span>Latitude: {activeCluster.lat.toFixed(4)}° N</span>
              <span>Longitude: {activeCluster.lng.toFixed(4)}° E</span>
            </div>
            <span className="text-[10px] text-teal-600 dark:text-teal-400 block pt-0.5">
              Verified SQLite Relational Geotag · Precision ±15m
            </span>
          </div>

          {/* Operational Metrics */}
          <div className="grid grid-cols-2 gap-2 text-xs font-mono">
            <div className="p-2.5 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800">
              <span className="text-[10px] text-slate-400 block">Registered Patients</span>
              <span className="text-sm font-bold text-slate-900 dark:text-white">
                {activeCluster.patientCount} patients
              </span>
            </div>
            <div className="p-2.5 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800">
              <span className="text-[10px] text-slate-400 block">Clinical Encounters</span>
              <span className="text-sm font-bold text-teal-700 dark:text-teal-400">
                {activeCluster.encounterCount} visits
              </span>
            </div>
          </div>

          {/* Facility Assignment */}
          <div className="text-xs space-y-1">
            <span className="font-semibold text-slate-500 block">Facility Level Assignment</span>
            <div className="p-2.5 bg-white dark:bg-slate-900 rounded-lg border border-slate-200 dark:border-slate-800 flex items-center gap-2">
              <Building2 className="w-4 h-4 text-teal-600 shrink-0" />
              <span className="font-medium text-slate-800 dark:text-slate-200">
                {activeCluster.facilityLevel}
              </span>
            </div>
          </div>

          {/* Top Clinical Diagnoses */}
          <div className="text-xs space-y-1.5">
            <span className="font-semibold text-slate-500 block">Prevalent Diagnoses in Cluster</span>
            <div className="space-y-1">
              {activeCluster.topDiagnoses.map((diag, i) => (
                <div
                  key={i}
                  className="px-2.5 py-1.5 bg-white dark:bg-slate-900 rounded border border-slate-200 dark:border-slate-800 text-[11px] text-slate-700 dark:text-slate-300 flex items-center justify-between"
                >
                  <span>{diag}</span>
                  <span className="w-2 h-2 rounded-full bg-teal-500" />
                </div>
              ))}
            </div>
          </div>

          {/* Acuity Status */}
          <div className="pt-2 border-t border-slate-200 dark:border-slate-700 flex items-center justify-between text-xs font-mono">
            <span className="text-slate-500">Predominant Acuity:</span>
            <span
              className={`px-2 py-0.5 rounded uppercase font-bold text-[10px] ${
                activeCluster.primaryAcuity === 'emergency'
                  ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-200'
                  : activeCluster.primaryAcuity === 'urgent'
                  ? 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-200'
                  : 'bg-teal-100 text-teal-800 dark:bg-teal-950 dark:text-teal-200'
              }`}
            >
              {activeCluster.primaryAcuity}
            </span>
          </div>

          {/* Mobile Clinic Fleet Dispatch Button */}
          <div className="pt-2">
            {dispatchedClusters[activeCluster.id] ? (
              <div className="p-2.5 rounded-xl bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-300 text-xs font-bold text-center font-mono">
                Van Deployed · Mission #{dispatchedClusters[activeCluster.id]}
              </div>
            ) : (
              <button
                type="button"
                onClick={handleDispatchMobileVan}
                className="w-full py-2.5 px-3 rounded-xl bg-teal-700 hover:bg-teal-800 text-white font-bold text-xs flex items-center justify-center gap-2 transition cursor-pointer"
              >
                <Navigation className="w-3.5 h-3.5" />
                <span>Dispatch Mobile Van to {activeCluster.village.split(' ')[0]}</span>
              </button>
            )}
          </div>
        </div>
      </div>
    </div>
  );
};
