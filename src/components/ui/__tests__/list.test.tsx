/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * UI kit lists: pagination maths, page reset and the bar.
 */
import React, { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { act, fireEvent, render, screen } from '@testing-library/react';
import { Pagination, SearchInput, usePagination } from '../list';

const Harness: React.FC<{ count: number }> = ({ count }) => {
  const [q, setQ] = useState('');
  const all = Array.from({ length: count }, (_, i) => `row-${i + 1}`);
  const rows = all.filter((r) => r.includes(q));
  const pg = usePagination(rows, { pageSize: 10, resetKey: q });
  return (
    <div>
      <SearchInput value={q} onChange={setQ} label="Search rows" />
      <ul>{pg.pageItems.map((r) => <li key={r}>{r}</li>)}</ul>
      <Pagination {...pg.bar} />
    </div>
  );
};

describe('list kit', () => {
  it('shows one page at a time and moves with next / previous', () => {
    render(<Harness count={25} />);
    expect(screen.getAllByRole('listitem')).toHaveLength(10);
    expect(screen.getByTestId('pagination-range').textContent).toBe('1–10 of 25');
    fireEvent.click(screen.getByRole('button', { name: 'Next page' }));
    fireEvent.click(screen.getByRole('button', { name: 'Next page' }));
    expect(screen.getAllByRole('listitem')).toHaveLength(5);
    expect(screen.getByTestId('pagination-range').textContent).toBe('21–25 of 25');
    expect((screen.getByRole('button', { name: 'Next page' }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.click(screen.getByRole('button', { name: 'Previous page' }));
    expect(screen.getByText('row-11')).toBeTruthy();
  });

  it('goes back to page 1 when the search changes, and the clear button empties it', () => {
    render(<Harness count={40} />);
    fireEvent.click(screen.getByRole('button', { name: 'Next page' }));
    expect(screen.getByText('row-11')).toBeTruthy();
    act(() => { fireEvent.change(screen.getByRole('searchbox', { name: 'Search rows' }), { target: { value: 'row-3' } }); });
    expect(screen.getByTestId('pagination-range').textContent).toBe('1–10 of 11');
    fireEvent.click(screen.getByRole('button', { name: 'Clear search' }));
    expect(screen.getByTestId('pagination-range').textContent).toBe('1–10 of 40');
  });

  it('changes the page size and hides the bar when everything fits', () => {
    const { unmount } = render(<Harness count={25} />);
    fireEvent.change(screen.getByRole('combobox', { name: 'Rows per page' }), { target: { value: '50' } });
    expect(screen.getAllByRole('listitem')).toHaveLength(25);
    unmount();
    render(<Harness count={8} />);
    expect(screen.queryByTestId('pagination')).toBeNull();
  });
});
