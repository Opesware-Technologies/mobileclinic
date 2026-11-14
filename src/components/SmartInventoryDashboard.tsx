/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Smart Inventory Dashboard
 * Opes Health Systems
 */

import React from 'react';
import {
  BarChart,
  Bar,
  XAxis,
  YAxis,
  CartesianGrid,
  Tooltip,
  Legend,
  ResponsiveContainer,
  Cell,
  PieChart,
  Pie,
} from 'recharts';
import { AlertTriangle, Package, Activity, Zap } from 'lucide-react';
import { InventoryItem, SyncQueueItem } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface SmartInventoryDashboardProps {
  inventory: InventoryItem[];
  onInventoryUpdated?: () => void;
  /** API mode: replaces the offline restock (the screen sends the receive request to the server). */
  onQuickRestock?: (item: InventoryItem, quantity: number) => void;
}

export const SmartInventoryDashboard: React.FC<SmartInventoryDashboardProps> = ({
  inventory,
  onInventoryUpdated,
  onQuickRestock,
}) => {
  // Critical items (at or below threshold)
  const criticalItems = inventory.filter((item) => item.stockQuantity <= item.minThreshold);

  const handleQuickRestock = (item: InventoryItem) => {
    if (onQuickRestock) { onQuickRestock(item, Math.max(100, item.minThreshold * 2)); return; }
    offlineDb.restockInventory({
      name: item.name,
      genericName: item.genericName,
      category: item.category,
      form: item.form,
      unit: item.unit,
      stockQuantity: Math.max(100, item.minThreshold * 2),
      minThreshold: item.minThreshold,
      batchNumber: item.batchNumber,
      expiryDate: item.expiryDate,
    });
    onInventoryUpdated?.();
  };
  
  // Sort items by stock level relative to threshold for the bar chart
  const barChartData = [...inventory]
    .sort((a, b) => (a.stockQuantity / a.minThreshold) - (b.stockQuantity / b.minThreshold))
    .slice(0, 10)
    .map(item => ({
      name: item.name.length > 15 ? item.name.substring(0, 12) + '...' : item.name,
      stock: item.stockQuantity,
      threshold: item.minThreshold,
      fullName: item.name
    }));

  // Category distribution
  const categoryDataMap = inventory.reduce((acc, item) => {
    acc[item.category] = (acc[item.category] || 0) + item.stockQuantity;
    return acc;
  }, {} as Record<string, number>);

  const pieChartData = Object.entries(categoryDataMap).map(([name, value]) => ({
    name: name.charAt(0).toUpperCase() + name.slice(1),
    value,
  }));

  const COLORS = ['#0d9488', '#0891b2', '#0284c7', '#2563eb', '#4f46e5', '#7c3aed', '#9333ea'];

  return (
    <div className="space-y-6">
      {/* Top Alerts Section */}
      {criticalItems.length > 0 && (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {criticalItems.map((item) => (
            <div 
              key={item.id}
              className="bg-rose-50 dark:bg-rose-950/30 border border-rose-200 dark:border-rose-900/50 rounded-2xl p-4 flex items-start gap-4 shadow-xs"
            >
              <div className="p-2 bg-rose-100 dark:bg-rose-900/40 rounded-xl text-rose-600 dark:text-rose-400">
                <AlertTriangle className="w-6 h-6" />
              </div>
              <div className="flex-1 min-w-0">
                <h4 className="text-sm font-bold text-rose-900 dark:text-rose-100 truncate">
                  {item.name}
                </h4>
                <div className="mt-1 flex items-baseline gap-2">
                  <span className="text-xl font-mono font-bold text-rose-700 dark:text-rose-400 tabular-nums">
                    {item.stockQuantity}
                  </span>
                  <span className="text-xs text-rose-600 dark:text-rose-300 font-medium">
                    / Threshold: {item.minThreshold} {item.unit}
                  </span>
                </div>
                <div className="mt-2 w-full bg-rose-200 dark:bg-rose-900/40 rounded-full h-1.5">
                  <div 
                    className="bg-rose-600 h-1.5 rounded-full" 
                    style={{ width: `${Math.min(100, (item.stockQuantity / item.minThreshold) * 100)}%` }}
                  />
                </div>
                <div className="mt-3 flex items-center justify-between gap-2">
                  <p className="text-[10px] font-bold text-rose-600 dark:text-rose-400 uppercase tracking-wider flex items-center gap-1">
                    <Zap className="w-3 h-3 fill-current" />
                    Low Stock
                  </p>
                  <button
                    type="button"
                    onClick={() => handleQuickRestock(item)}
                    className="px-2.5 py-1 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-[10px] font-bold uppercase tracking-wider transition cursor-pointer"
                  >
                    + Restock CENAME Lot
                  </button>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Main Charts Row */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Stock vs Threshold Bar Chart */}
        <div className="lg:col-span-2 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs">
          <div className="flex items-center justify-between mb-6">
            <div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Activity className="w-4 h-4 text-teal-600" />
                Stock Levels vs. Reorder Thresholds
              </h3>
              <p className="text-[11px] text-slate-500 mt-1">Top 10 priority items by relative scarcity</p>
            </div>
          </div>
          <div className="h-72 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={barChartData}
                layout="vertical"
                margin={{ top: 5, right: 30, left: 20, bottom: 5 }}
              >
                <CartesianGrid strokeDasharray="3 3" horizontal={true} vertical={false} stroke="#e2e8f0" opacity={0.5} />
                <XAxis type="number" hide />
                <YAxis 
                  dataKey="name" 
                  type="category" 
                  tick={{ fontSize: 10, fontWeight: 500 }} 
                  width={100}
                  axisLine={false}
                  tickLine={false}
                />
                <Tooltip 
                  cursor={{ fill: 'transparent' }}
                  content={({ active, payload }) => {
                    if (active && payload && payload.length) {
                      const data = payload[0].payload;
                      return (
                        <div className="bg-slate-900 text-white p-3 rounded-xl shadow-xl border border-slate-700 text-xs">
                          <p className="font-bold mb-1">{data.fullName}</p>
                          <div className="space-y-1 font-mono">
                            <p className="flex justify-between gap-4 text-emerald-400">
                              <span>Current Stock:</span> <span>{data.stock}</span>
                            </p>
                            <p className="flex justify-between gap-4 text-slate-400">
                              <span>Threshold:</span> <span>{data.threshold}</span>
                            </p>
                          </div>
                        </div>
                      );
                    }
                    return null;
                  }}
                />
                <Bar dataKey="stock" radius={[0, 4, 4, 0]} barSize={12}>
                  {barChartData.map((entry, index) => (
                    <Cell 
                      key={`cell-${index}`} 
                      fill={entry.stock <= entry.threshold ? '#e11d48' : '#0d9488'} 
                    />
                  ))}
                </Bar>
                <Bar dataKey="threshold" fill="#cbd5e1" radius={[0, 4, 4, 0]} barSize={12} opacity={0.3} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>

        {/* Category Breakdown */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs">
          <div className="flex items-center justify-between mb-6">
            <div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Package className="w-4 h-4 text-teal-600" />
                Category Distribution
              </h3>
              <p className="text-[11px] text-slate-500 mt-1">Total units by formulary class</p>
            </div>
          </div>
          <div className="h-56 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={pieChartData}
                  cx="50%"
                  cy="50%"
                  innerRadius={60}
                  outerRadius={80}
                  paddingAngle={5}
                  dataKey="value"
                >
                  {pieChartData.map((entry, index) => (
                    <Cell key={`cell-${index}`} fill={COLORS[index % COLORS.length]} />
                  ))}
                </Pie>
                <Tooltip 
                  content={({ active, payload }) => {
                    if (active && payload && payload.length) {
                      return (
                        <div className="bg-white dark:bg-slate-800 p-2 rounded-lg shadow-lg border border-slate-200 dark:border-slate-700 text-[11px]">
                          <span className="font-bold">{payload[0].name}:</span> {payload[0].value} units
                        </div>
                      );
                    }
                    return null;
                  }}
                />
              </PieChart>
            </ResponsiveContainer>
          </div>
          <div className="mt-4 grid grid-cols-2 gap-2">
            {pieChartData.slice(0, 6).map((entry, index) => (
              <div key={entry.name} className="flex items-center gap-1.5">
                <div className="w-2 h-2 rounded-full" style={{ backgroundColor: COLORS[index % COLORS.length] }} />
                <span className="text-[10px] font-medium text-slate-600 dark:text-slate-400 truncate">
                  {entry.name}
                </span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Quick Summary Row */}
      <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
        <div className="bg-slate-900 text-white rounded-2xl p-5 shadow-lg relative overflow-hidden group">
          <div className="relative z-10">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Health Index</span>
            <div className="mt-2 text-3xl font-mono font-bold">
              {Math.round(((inventory.length - criticalItems.length) / inventory.length) * 100)}%
            </div>
            <p className="mt-1 text-[11px] text-slate-400">Items above safety threshold</p>
          </div>
          <Activity className="absolute -right-4 -bottom-4 w-24 h-24 text-white opacity-[0.03] group-hover:opacity-[0.07] transition-opacity rotate-12" />
        </div>

        <div className="bg-emerald-50 dark:bg-emerald-900/10 border border-emerald-100 dark:border-emerald-900/20 rounded-2xl p-5">
          <span className="text-[10px] font-bold text-emerald-600 dark:text-emerald-400 uppercase tracking-widest">Stock Stability</span>
          <div className="mt-2 text-3xl font-mono font-bold text-emerald-900 dark:text-emerald-100">
            High
          </div>
          <p className="mt-1 text-[11px] text-emerald-600/70 dark:text-emerald-400/70">85% of batches {'>'} 6mo expiry</p>
        </div>

        <div className="bg-blue-50 dark:bg-blue-900/10 border border-blue-100 dark:border-blue-900/20 rounded-2xl p-5">
          <span className="text-[10px] font-bold text-blue-600 dark:text-blue-400 uppercase tracking-widest">Replenishment</span>
          <div className="mt-2 text-3xl font-mono font-bold text-blue-900 dark:text-blue-100">
            {inventory.filter(i => i.stockQuantity > i.minThreshold * 5).length}
          </div>
          <p className="mt-1 text-[11px] text-blue-600/70 dark:text-blue-400/70">Fully saturated stock types</p>
        </div>

        <div className="bg-amber-50 dark:bg-amber-900/10 border border-amber-100 dark:border-amber-900/20 rounded-2xl p-5">
          <span className="text-[10px] font-bold text-amber-600 dark:text-amber-400 uppercase tracking-widest">Pending Sync</span>
          <div className="mt-2 text-3xl font-mono font-bold text-amber-900 dark:text-amber-100">
            {offlineDb.getSyncQueue().filter((q: SyncQueueItem) => q.entity === 'inventory_items').length}
          </div>
          <p className="mt-1 text-[11px] text-amber-600/70 dark:text-amber-400/70">Deductions to be replicated</p>
        </div>
      </div>
    </div>
  );
};
