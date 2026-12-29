import React from 'react';
import { RefreshCw } from 'lucide-react';

interface ErrorBoundaryProps {
  children: React.ReactNode;
  scope?: 'app' | 'viewport';
  onReset?: () => void;
}

interface ErrorBoundaryState {
  hasError: boolean;
  message: string;
}

export class ErrorBoundary extends React.Component<ErrorBoundaryProps, ErrorBoundaryState> {
  constructor(props: ErrorBoundaryProps) {
    super(props);
    this.state = { hasError: false, message: '' };
  }

  static getDerivedStateFromError(error: Error): ErrorBoundaryState {
    return {
      hasError: true,
      message: error?.message || 'Unexpected rendering error',
    };
  }

  componentDidCatch(_error: Error): void {
    // Kept intentionally quiet to preserve zero-telemetry privacy.
  }

  private handleReset = () => {
    this.setState({ hasError: false, message: '' });
    this.props.onReset?.();
  };

  render() {
    if (!this.state.hasError) {
      return this.props.children;
    }

    const isViewport = this.props.scope === 'viewport';

    return (
      <div
        className={`flex flex-col items-center justify-center bg-black px-6 text-center text-white ${
          isViewport ? 'flex-1' : 'h-full min-h-screen'
        }`}
      >
        <h2 className="text-[18px] font-semibold tracking-tight">
          {isViewport ? "This tab ran into an issue" : 'Minimal Browser hit an error'}
        </h2>
        <p className="mt-2 max-w-md text-[14px] text-[#8A8A8A]">
          {this.state.message}
        </p>
        <button
          type="button"
          onClick={this.handleReset}
          className="mt-5 flex items-center gap-2 rounded-full bg-[#4D6BFE] px-5 py-2.5 text-[13px] font-semibold text-white transition-colors hover:bg-[#3D5BE0]"
        >
          <RefreshCw className="h-3.5 w-3.5" />
          Reload view
        </button>
      </div>
    );
  }
}
