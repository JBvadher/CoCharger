import { Navigate, Route, Routes } from 'react-router';
import AddressesPage from '../features/account/AddressesPage';
import ProfilePage from '../features/account/ProfilePage';
import BookingPage from '../features/bookings/BookingPage';
import BookingsPage from '../features/bookings/BookingsPage';
import DashboardPage from '../features/bookings/DashboardPage';
import ChangePasswordPage from '../features/auth/ChangePasswordPage';
import LoginPage from '../features/auth/LoginPage';
import RegisterPage from '../features/auth/RegisterPage';
import HostDashboardPage from '../features/host/HostDashboardPage';
import ListingPage from '../features/host/ListingPage';
import ListingsPage from '../features/host/ListingsPage';
import NewListingPage from '../features/host/NewListingPage';
import OnboardingPage from '../features/host/OnboardingPage';
import AboutPage from '../features/public/AboutPage';
import BecomeHostPage from '../features/public/BecomeHostPage';
import ContactPage from '../features/public/ContactPage';
import FaqPage from '../features/public/FaqPage';
import HomePage from '../features/public/HomePage';
import HowItWorksPage from '../features/public/HowItWorksPage';
import ChargerPage from '../features/search/ChargerPage';
import FindChargersPage from '../features/search/FindChargersPage';
import VehiclesPage from '../features/vehicles/VehiclesPage';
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
        <Route path="/chargers/:chargerId" element={<ChargerPage />} />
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
          <Route path="/dashboard" element={<DashboardPage />} />
          <Route path="/bookings" element={<BookingsPage />} />
          <Route path="/bookings/:reference" element={<BookingPage />} />
          <Route path="/vehicles" element={<VehiclesPage />} />

          <Route path="/account" element={<Navigate to="/account/profile" replace />} />
          <Route path="/account/profile" element={<ProfilePage />} />
          <Route path="/account/addresses" element={<AddressesPage />} />
          <Route path="/account/password" element={<ChangePasswordPage />} />

          {/* Open to drivers too: this is where they become a host. */}
          <Route path="/host/onboarding/:step?" element={<OnboardingPage />} />
          <Route element={<RequireRole role="HOST" />}>
            <Route path="/host" element={<HostDashboardPage />} />
            <Route path="/host/chargers" element={<ListingsPage />} />
            <Route path="/host/chargers/new" element={<NewListingPage />} />
            <Route path="/host/chargers/:chargerId/:step?" element={<ListingPage />} />
            <Route path="/host/*" element={<NotFoundPage />} />
          </Route>
          {/* Admin pages are added below this guard by their own module. */}
          <Route element={<RequireRole role="ADMIN" />}>
            <Route path="/admin/*" element={<NotFoundPage />} />
          </Route>
        </Route>
      </Route>
    </Routes>
  );
}
