import { SelectHTMLAttributes, forwardRef } from 'react';
import clsx from 'clsx';
import { ChevronDown } from 'lucide-react';

interface SelectProps extends SelectHTMLAttributes<HTMLSelectElement> {
  label?: string;
  error?: string;
  helperText?: string;
}

const Select = forwardRef<HTMLSelectElement, SelectProps>(
  ({ label, error, helperText, className, children, ...props }, ref) => {
    return (
      <div className="w-full">
        {label && (
          <label className="block text-sm font-medium text-carbon-300 mb-2">
            {label}
            {props.required && <span className="text-coral-400 ml-1">*</span>}
          </label>
        )}
        <div className="relative">
          <select
            ref={ref}
            className={clsx(
              'w-full appearance-none px-4 py-2.5 bg-carbon-800/60 border rounded-lg',
              'text-carbon-100',
              'focus:outline-none focus:ring-2 focus:ring-electric-500/50 focus:border-electric-500/60',
              'transition-all duration-200 cursor-pointer',
              error && 'border-coral-500/50 focus:border-coral-500/60 focus:ring-coral-500/50',
              !error && 'border-carbon-700/50',
              'pr-10',
              className
            )}
            {...props}
          >
            {children}
          </select>
          <ChevronDown className="absolute right-3 top-1/2 -translate-y-1/2 w-4 h-4 text-carbon-500 pointer-events-none" />
        </div>
        {error && (
          <p className="mt-1.5 text-sm text-coral-400">{error}</p>
        )}
        {helperText && !error && (
          <p className="mt-1.5 text-xs text-carbon-500">{helperText}</p>
        )}
      </div>
    );
  }
);

Select.displayName = 'Select';

export default Select;

