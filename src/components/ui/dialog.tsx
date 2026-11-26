/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Universal Modal Dialog & Form Action Shell for Medicabria IHIS.
 * Provides unified backdrop, single-elevation institutional card styling,
 * keyboard accessibility (Esc listener, outside click), responsive max-height scrolling,
 * and standardized DialogActions and Field primitives for all form actions across the platform.
 * Opes Health Systems
 */

import React, { useEffect, useId, useRef } from 'react';
import { X, type LucideIcon } from 'lucide-react';

const cx = (...parts: Array<string | false | null | undefined>) => parts.filter(Boolean).join(' ');

export type DialogSize =
  | 'sm'
  | 'md'
  | 'lg'
  | 'xl'
  | '2xl'
  | '3xl'
  | '4xl'
  | 'full'
  | 'max-w-md'
  | 'max-w-lg'
  | 'max-w-xl'
  | 'max-w-2xl'
  | 'max-w-3xl'
  | 'max-w-4xl'
  | 'max-w-5xl'
  | 'max-w-6xl';

const SIZE_MAP: Record<string, string> = {
  sm: 'max-w-md',
  md: 'max-w-xl',
  lg: 'max-w-2xl',
  xl: 'max-w-3xl',
  '2xl': 'max-w-4xl',
  '3xl': 'max-w-5xl',
  '4xl': 'max-w-6xl',
  full: 'max-w-6xl',
  'max-w-md': 'max-w-md',
  'max-w-lg': 'max-w-lg',
  'max-w-xl': 'max-w-xl',
  'max-w-2xl': 'max-w-2xl',
  'max-w-3xl': 'max-w-3xl',
  'max-w-4xl': 'max-w-4xl',
  'max-w-5xl': 'max-w-5xl',
  'max-w-6xl': 'max-w-6xl',
};

export interface DialogProps {
  title: string | React.ReactNode;
  subtitle?: string | React.ReactNode;
  icon?: LucideIcon | React.ComponentType<{ className?: string }> | React.ReactNode;
  onClose?: () => void;
  closeLabel?: string;
  size?: DialogSize;
  wide?: boolean;
  printable?: boolean;
  onSubmit?: (e: React.FormEvent) => void;
  footer?: React.ReactNode;
  children: React.ReactNode;
  className?: string;
  bodyClassName?: string;
  role?: 'dialog' | 'alertdialog';
  'aria-describedby'?: string;
  'aria-label'?: string;
  closeOnBackdropClick?: boolean;
  closeOnEscape?: boolean;
  testId?: string;
}

/**
 * Universal Dialog Shell: solid white on frosted scrim, unified institutional header,
 * accessible keyboard dismiss, viewport-safe scrolling, and responsive actions.
 */
export const Dialog: React.FC<DialogProps> = ({
  title,
  subtitle,
  icon,
  onClose,
  closeLabel = 'Close',
  size = 'md',
  wide,
  printable = false,
  onSubmit,
  footer,
  children,
  className,
  bodyClassName,
  role = 'dialog',
  'aria-describedby': ariaDescribedBy,
  'aria-label': ariaLabelProp,
  closeOnBackdropClick = true,
  closeOnEscape = true,
  testId,
}) => {
  const generatedId = useId();
  const titleId = `${generatedId}-title`;
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!closeOnEscape || !onClose) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.stopPropagation();
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [closeOnEscape, onClose]);

  const resolvedWidth = wide ? 'max-w-3xl' : SIZE_MAP[size] || 'max-w-xl';

  const cardInner = (
    <>
      {/* Header bar */}
      <div
        className={cx(
          'px-5 sm:px-6 py-4 border-b border-slate-100 flex items-start justify-between gap-3 shrink-0 bg-white rounded-t-2xl',
          printable && 'no-print',
        )}
      >
        <div className="flex items-start gap-3 min-w-0">
          {icon && (
            <span
              aria-hidden="true"
              className="w-10 h-10 rounded-xl bg-[#10345F]/8 text-[#10345F] flex items-center justify-center shrink-0 mt-0.5"
            >
              {React.isValidElement(icon)
                ? icon
                : typeof icon === 'function'
                ? React.createElement(icon as React.ComponentType<{ className?: string }>, { className: 'w-5 h-5' })
                : null}
            </span>
          )}
          <div className="min-w-0">
            <h2 id={titleId} className="text-base sm:text-lg font-semibold tracking-tight text-[#10345F] break-words">
              {title}
            </h2>
            {subtitle && (
              <p className="text-xs sm:text-sm text-slate-500 mt-0.5 break-words">
                {subtitle}
              </p>
            )}
          </div>
        </div>

        {onClose && (
          <button
            type="button"
            onClick={onClose}
            aria-label={closeLabel}
            className={cx(
              'w-9 h-9 sm:w-10 sm:h-10 -mr-1.5 -mt-1 inline-flex items-center justify-center rounded-xl text-slate-400 hover:text-slate-700 hover:bg-slate-100 transition-colors cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F]',
              printable && 'no-print',
            )}
          >
            <X className="w-5 h-5" aria-hidden="true" />
          </button>
        )}
      </div>

      {/* Scrollable Form Body */}
      <div className={cx('px-5 sm:px-6 py-5 overflow-y-auto flex-1 min-h-0 text-slate-800 space-y-4', bodyClassName)}>
        {children}
      </div>

      {/* Optional Direct Footer */}
      {footer && (
        <div
          className={cx(
            'px-5 sm:px-6 py-3.5 border-t border-slate-100 bg-slate-50/75 rounded-b-2xl flex flex-wrap items-center justify-end gap-2.5 shrink-0',
            printable && 'no-print',
          )}
        >
          {footer}
        </div>
      )}
    </>
  );

  return (
    <div
      role="presentation"
      data-testid={testId || 'universal-dialog'}
      className="fixed inset-0 z-50 flex items-center justify-center p-3 sm:p-4 md:p-6 bg-slate-950/50 backdrop-blur-[2px] overflow-y-auto animate-in fade-in duration-150"
      onClick={(e) => {
        if (closeOnBackdropClick && onClose && e.target === e.currentTarget) {
          onClose();
        }
      }}
    >
      {onSubmit ? (
        <form
          role={role}
          aria-modal="true"
          aria-labelledby={typeof title === 'string' ? titleId : undefined}
          aria-label={ariaLabelProp || (typeof title === 'string' ? title : undefined)}
          aria-describedby={ariaDescribedBy}
          onSubmit={onSubmit}
          className={cx(
            'bg-white rounded-2xl border border-slate-200/90 shadow-2xl w-full min-w-0 max-h-[92vh] flex flex-col my-auto overflow-hidden animate-in zoom-in-95 duration-150',
            resolvedWidth,
            className,
          )}
        >
          {cardInner}
        </form>
      ) : (
        <div
          ref={containerRef}
          role={role}
          aria-modal="true"
          aria-labelledby={typeof title === 'string' ? titleId : undefined}
          aria-label={ariaLabelProp || (typeof title === 'string' ? title : undefined)}
          aria-describedby={ariaDescribedBy}
          className={cx(
            'bg-white rounded-2xl border border-slate-200/90 shadow-2xl w-full min-w-0 max-h-[92vh] flex flex-col my-auto overflow-hidden animate-in zoom-in-95 duration-150',
            resolvedWidth,
            className,
          )}
        >
          {cardInner}
        </div>
      )}
    </div>
  );
};

/** Standard Dialog Actions bar (bottom right, secondary left of primary) */
export const DialogActions: React.FC<{
  children: React.ReactNode;
  className?: string;
  align?: 'end' | 'start' | 'between' | 'center';
  alignment?: 'end' | 'start' | 'between' | 'center';
}> = ({ children, className, align, alignment }) => {
  const effectiveAlign = align ?? alignment ?? 'end';
  const alignCls =
    effectiveAlign === 'between'
      ? 'justify-between'
      : effectiveAlign === 'start'
      ? 'justify-start'
      : effectiveAlign === 'center'
      ? 'justify-center'
      : 'justify-end';

  return (
    <div
      data-testid="dialog-actions"
      className={cx(
        'mt-5 pt-4 border-t border-slate-100 flex flex-wrap items-center gap-2.5',
        alignCls,
        className,
      )}
    >
      {children}
    </div>
  );
};

/** Universal form field wrapper with clean label, optional required asterisk, and error hint */
export const Field: React.FC<{
  label?: string | React.ReactNode;
  hint?: string | React.ReactNode;
  error?: React.ReactNode;
  required?: boolean;
  className?: string;
  children: React.ReactNode;
}> = ({ label, hint, error, required, className, children }) => (
  <div className={cx('min-w-0', className)}>
    {label && (
      <label className="block mb-1.5">
        <span className="block text-xs sm:text-sm font-semibold text-slate-800">
          {label}
          {required && (
            <span className="text-red-600 font-bold ml-0.5" aria-hidden="true">
              *
            </span>
          )}
        </span>
      </label>
    )}
    {children}
    {hint && !error && <p className="text-xs text-slate-500 mt-1">{hint}</p>}
    {error && <div className="text-xs text-red-600 font-medium mt-1">{error}</div>}
  </div>
);

// Convenient alias for backwards compatibility
export { Dialog as FormModal, Dialog as Modal };
