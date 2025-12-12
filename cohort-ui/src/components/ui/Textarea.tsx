import { TextareaHTMLAttributes, forwardRef } from 'react';
import clsx from 'clsx';

interface TextareaProps extends TextareaHTMLAttributes<HTMLTextAreaElement> {
  label?: string;
  error?: string;
  helperText?: string;
}

const Textarea = forwardRef<HTMLTextAreaElement, TextareaProps>(
  ({ label, error, helperText, className, ...props }, ref) => {
    return (
      <div className="w-full">
        {label && (
          <label className="block text-sm font-semibold text-carbon-300 mb-2.5">
            {label}
            {props.required && <span className="text-coral-400 ml-1">*</span>}
          </label>
        )}
        <textarea
          ref={ref}
          className={clsx(
            'w-full px-4 py-3 bg-carbon-850/60 border rounded-xl',
            'text-carbon-100 placeholder-carbon-600 font-medium',
            'focus:outline-none focus:ring-2 focus:ring-electric-500/40 focus:border-electric-500/60 focus:bg-carbon-850/80',
            'transition-all duration-200 resize-none shadow-sm',
            error && 'border-coral-500/50 focus:border-coral-500/60 focus:ring-coral-500/40 bg-coral-500/5',
            !error && 'border-carbon-800/60 hover:border-carbon-700/60',
            className
          )}
          {...props}
        />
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

Textarea.displayName = 'Textarea';

export default Textarea;

