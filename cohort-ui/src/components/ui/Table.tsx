import { ReactNode } from 'react';
import clsx from 'clsx';

interface TableProps {
  children: ReactNode;
  className?: string;
}

export function Table({ children, className }: TableProps) {
  return (
    <div className="overflow-x-auto">
      <table className={clsx('w-full', className)}>
        {children}
      </table>
    </div>
  );
}

interface TableHeaderProps {
  children: ReactNode;
  className?: string;
}

export function TableHeader({ children, className }: TableHeaderProps) {
  return (
    <thead className={clsx('bg-carbon-850/80 backdrop-blur-sm border-b border-carbon-850/80', className)}>
      {children}
    </thead>
  );
}

interface TableRowProps {
  children: ReactNode;
  className?: string;
  onClick?: () => void;
}

export function TableRow({ children, className, onClick }: TableRowProps) {
  return (
    <tr
      className={clsx(
        'border-b border-carbon-850/60 transition-all duration-200',
        onClick && 'cursor-pointer hover:bg-carbon-850/50',
        !onClick && 'hover:bg-carbon-850/30',
        className
      )}
      onClick={onClick}
    >
      {children}
    </tr>
  );
}

interface TableHeadProps {
  children: ReactNode;
  className?: string;
  sortable?: boolean;
  sortDirection?: 'asc' | 'desc' | null;
  onSort?: () => void;
}

export function TableHead({ children, className, sortable, sortDirection, onSort }: TableHeadProps) {
  return (
    <th
      className={clsx(
        'px-7 py-5 text-left text-xs font-bold text-carbon-400 uppercase tracking-wider',
        sortable && 'cursor-pointer select-none hover:text-carbon-200 transition-colors',
        className
      )}
      onClick={sortable ? onSort : undefined}
    >
      <div className="flex items-center gap-2">
        <span>{children}</span>
        {sortable && (
          <span className={clsx(
            'text-sm transition-colors',
            sortDirection ? 'text-electric-400' : 'text-carbon-600'
          )}>
            {sortDirection === 'asc' ? '↑' : sortDirection === 'desc' ? '↓' : '↕'}
          </span>
        )}
      </div>
    </th>
  );
}

interface TableCellProps {
  children: ReactNode;
  className?: string;
}

export function TableCell({ children, className }: TableCellProps) {
  return (
    <td className={clsx('px-7 py-5 text-sm text-carbon-200', className)}>
      {children}
    </td>
  );
}

interface TableBodyProps {
  children: ReactNode;
  className?: string;
}

export function TableBody({ children, className }: TableBodyProps) {
  return (
    <tbody className={clsx('divide-y divide-carbon-850/60 bg-carbon-925/40', className)}>
      {children}
    </tbody>
  );
}

