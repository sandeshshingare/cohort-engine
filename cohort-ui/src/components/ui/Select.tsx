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
          <label className="block text-sm font-semibold text-carbon-300 mb-2.5">
            {label}
            {props.required && <span className="text-coral-400 ml-1">*</span>}
          </label>
        )}
        <div className="relative">
          <select
            ref={ref}
            className={clsx(
              'w-full appearance-none px-4 py-3 bg-carbon-850/60 border rounded-xl',
              'text-carbon-100 font-medium',
              'focus:outline-none focus:ring-2 focus:ring-electric-500/40 focus:border-electric-500/60 focus:bg-carbon-850/80',
              'transition-all duration-200 cursor-pointer shadow-sm',
              error && 'border-coral-500/50 focus:border-coral-500/60 focus:ring-coral-500/40 bg-coral-500/5',
              !error && 'border-carbon-800/60 hover:border-carbon-700/60',
              'pr-11',
              className
            )}
            {...props}
          >
            {children}
          </select>
          <ChevronDown className="absolute right-3.5 top-1/2 -translate-y-1/2 w-5 h-5 text-carbon-500 pointer-events-none" />
        </div>
        {error && (
          <p className="mt-2 text-sm text-coral-400 font-medium">{error}</p>
        )}
        {helperText && !error && (
          <p className="mt-2 text-xs text-carbon-500">{helperText}</p>
        )}
      </div>
    );
  }
);

Select.displayName = 'Select';

export default Select;

