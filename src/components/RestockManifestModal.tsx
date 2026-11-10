/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Pharmacy Restock Manifest
 * Opes Health Systems
 */

import React from 'react';
import { Printer, X, PackageCheck, AlertTriangle, FileText } from 'lucide-react';
import { InventoryItem } from '../types/index.ts';

interface RestockManifestModalProps {
  inventory: InventoryItem[];
  onClose: () => void;
}

export const RestockManifestModal: React.FC<RestockManifestModalProps> = ({
  inventory,
  onClose,
}) => {
  const handlePrint = () => {
    window.print();
  };

  const lowStockItems = inventory.filter((i) => i.stockQuantity <= i.minThreshold);
  const regularItems = inventory.filter((i) => i.stockQuantity > i.minThreshold);

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-xs overflow-y-auto">
      <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-2xl w-full p-6 sm:p-8 shadow-2xl border border-slate-200 dark:border-slate-800 my-8 space-y-6 print-card">
        {/* Top Controls */}
        <div className="flex items-center justify-between pb-4 border-b border-slate-100 dark:border-slate-800 no-print">
          <div className="flex items-center gap-2">
            <FileText className="w-5 h-5 text-teal-600" />
            <h3 className="text-base font-bold text-slate-900 dark:text-white">
              Mobile Van Pharmacy Restock Manifest
            </h3>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={handlePrint}
              className="flex items-center gap-1.5 px-4 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs"
            >
              <Printer className="w-4 h-4" />
              <span>Print Manifest</span>
            </button>
            <button
              onClick={onClose}
              className="p-1.5 text-slate-400 hover:text-slate-600 rounded-lg"
            >
              <X className="w-5 h-5" />
            </button>
          </div>
        </div>

        {/* Printable Manifest Header */}
        <div className="border-b border-slate-200 dark:border-slate-800 pb-4 flex items-center justify-between">
          <div>
            <h2 className="text-lg font-bold text-slate-900 dark:text-white">
              Opes Health Systems · Mobile Clinic Depot Reorder
            </h2>
            <div className="text-xs text-slate-500 mt-0.5">
              <span>Van Unit: #MC-04</span>
              <span className="mx-2">·</span>
              <span>Generated: {new Date().toLocaleDateString()}</span>
            </div>
          </div>
          <span className="text-xs font-mono font-bold px-2.5 py-1 rounded bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
            DEPOT ORDER
          </span>
        </div>

        {/* Urgent Low-Stock Items Table */}
        <div className="space-y-2">
          <div className="flex items-center gap-2 text-rose-600 dark:text-rose-400 text-xs font-bold uppercase tracking-wider">
            <AlertTriangle className="w-4 h-4" />
            <span>Priority Reorder Items (Below Minimum Threshold)</span>
          </div>

          <table className="w-full text-left text-xs border border-rose-200 dark:border-rose-950 rounded-xl overflow-hidden">
            <thead className="bg-rose-50 dark:bg-rose-950/40 text-rose-900 dark:text-rose-200 font-semibold border-b border-rose-200">
              <tr>
                <th className="p-2.5">Medication Name</th>
                <th className="p-2.5">Category</th>
                <th className="p-2.5 text-right">In Van</th>
                <th className="p-2.5 text-right">Min Safe</th>
                <th className="p-2.5 text-right">Recommended Order</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-rose-100 dark:divide-rose-950">
              {lowStockItems.length === 0 ? (
                <tr>
                  <td colSpan={5} className="p-4 text-center text-slate-500">
                    All items currently above minimum threshold.
                  </td>
                </tr>
              ) : (
                lowStockItems.map((item) => (
                  <tr key={item.id} className="bg-white dark:bg-slate-900">
                    <td className="p-2.5 font-bold text-slate-900 dark:text-white">
                      {item.name} ({item.form})
                    </td>
                    <td className="p-2.5 capitalize text-slate-500">{item.category}</td>
                    <td className="p-2.5 text-right font-mono font-bold text-rose-600">
                      {item.stockQuantity} {item.unit}
                    </td>
                    <td className="p-2.5 text-right font-mono text-slate-500">
                      {item.minThreshold}
                    </td>
                    <td className="p-2.5 text-right font-mono font-bold text-teal-600">
                      +{item.minThreshold * 3 - item.stockQuantity} {item.unit}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        {/* Full Formulary Status Table */}
        <div className="space-y-2 text-xs">
          <span className="font-bold text-slate-900 dark:text-white block uppercase tracking-wider text-[11px]">
            Complete Mobile Van Formulary Status
          </span>
          <table className="w-full text-left text-xs border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
            <thead className="bg-slate-50 dark:bg-slate-800 text-slate-600 dark:text-slate-300 font-semibold border-b border-slate-200">
              <tr>
                <th className="p-2.5">Item Name</th>
                <th className="p-2.5">Batch #</th>
                <th className="p-2.5">Expiry Date</th>
                <th className="p-2.5 text-right">Current Qty</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
              {regularItems.map((item) => (
                <tr key={item.id} className="bg-white dark:bg-slate-900">
                  <td className="p-2.5 font-medium text-slate-900 dark:text-white">
                    {item.name}
                  </td>
                  <td className="p-2.5 font-mono text-slate-500">{item.batchNumber}</td>
                  <td className="p-2.5 font-mono text-slate-500">{item.expiryDate}</td>
                  <td className="p-2.5 text-right font-mono text-slate-900 dark:text-white">
                    {item.stockQuantity} {item.unit}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {/* Procurement Sign-off Block */}
        <div className="pt-6 border-t border-slate-200 dark:border-slate-800 grid grid-cols-2 gap-8 text-xs text-slate-500">
          <div>
            <span className="font-semibold block text-slate-800 dark:text-slate-200">
              Requested by Mobile Clinic Pharmacist:
            </span>
            <div className="mt-3 pt-1 border-t border-dashed border-slate-400 w-44 font-mono">
              Pharm. David Mensah
            </div>
          </div>
          <div>
            <span className="font-semibold block text-slate-800 dark:text-slate-200">
              Central Depot Supply Approval:
            </span>
            <div className="mt-3 pt-1 border-t border-dashed border-slate-400 w-44 font-mono">
              Signature & Date
            </div>
          </div>
        </div>

        <div className="flex justify-end pt-2 no-print">
          <button
            onClick={onClose}
            className="px-4 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-100 rounded-lg"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
};
