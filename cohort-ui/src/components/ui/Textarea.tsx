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
          <label className="block text-sm font-medium text-carbon-300 mb-2">
            {label}
            {props.required && <span className="text-coral-400 ml-1">*</span>}
          </label>
        )}
        <textarea
          ref={ref}
          className={clsx(
            'w-full px-4 py-2.5 bg-carbon-800/60 border rounded-lg',
            'text-carbon-100 placeholder-carbon-500',
            'focus:outline-none focus:ring-2 focus:ring-electric-500/50 focus:border-electric-500/60',
            'transition-all duration-200 resize-none',
            error && 'border-coral-500/50 focus:border-coral-500/60 focus:ring-coral-500/50',
            !error && 'border-carbon-700/50',
            className
          )}
          {...props}
        />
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

Textarea.displayName = 'Textarea';

export default Textarea;

