import { Link } from 'react-router';
import AppRoutes from './routes';

export default function App() {
  return (
    <div className="app">
      <header className="app-header">
        <Link to="/" className="brand">
          EVShare
        </Link>
      </header>
      <main className="app-main">
        <AppRoutes />
      </main>
    </div>
  );
}
