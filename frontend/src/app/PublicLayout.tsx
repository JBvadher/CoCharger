import { Outlet } from 'react-router';
import Footer from './Footer';
import Header from './Header';

export default function PublicLayout() {
  return (
    <>
      <Header />
      <main id="main" tabIndex={-1}>
        <Outlet />
      </main>
      <Footer />
    </>
  );
}
