import { Navigate, Route, Routes } from 'react-router';
import AddressesPage from '../features/account/AddressesPage';
import ProfilePage from '../features/account/ProfilePage';
import ChangePasswordPage from '../features/auth/ChangePasswordPage';
import LoginPage from '../features/auth/LoginPage';
import RegisterPage from '../features/auth/RegisterPage';
import AboutPage from '../features/public/AboutPage';
import BecomeHostPage from '../features/public/BecomeHostPage';
import ContactPage from '../features/public/ContactPage';
import FaqPage from '../features/public/FaqPage';
import HomePage from '../features/public/HomePage';
import HowItWorksPage from '../features/public/HowItWorksPage';
import FindChargersPage from '../features/search/FindChargersPage';
import AccountLayout from './AccountLayout';
import { RequireAuth, RequireRole } from './guards';
import NotFoundPage from './NotFoundPage';
import PublicLayout from './PublicLayout';

export default function AppRoutes() {
  return (
    <Routes>
      <Route element={<PublicLayout />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/chargers" element={<FindChargersPage />} />
        <Route path="/become-a-host" element={<BecomeHostPage />} />
        <Route path="/how-it-works" element={<HowItWorksPage />} />
        <Route path="/about" element={<AboutPage />} />
        <Route path="/contact" element={<ContactPage />} />
        <Route path="/faq" element={<FaqPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="*" element={<NotFoundPage />} />
      </Route>

      <Route element={<RequireAuth />}>
        <Route element={<AccountLayout />}>
          <Route path="/account" element={<Navigate to="/account/profile" replace />} />
          <Route path="/account/profile" element={<ProfilePage />} />
          <Route path="/account/addresses" element={<AddressesPage />} />
          <Route path="/account/password" element={<ChangePasswordPage />} />

          {/* Host and admin pages are added below these guards by their own modules. */}
          <Route element={<RequireRole role="HOST" />}>
            <Route path="/host/*" element={<NotFoundPage />} />
          </Route>
          <Route element={<RequireRole role="ADMIN" />}>
            <Route path="/admin/*" element={<NotFoundPage />} />
          </Route>
        </Route>
      </Route>
    </Routes>
  );
}
