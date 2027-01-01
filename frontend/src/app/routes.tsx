import { Route, Routes } from 'react-router';
import LoginPage from '../features/auth/LoginPage';
import RegisterPage from '../features/auth/RegisterPage';
import AboutPage from '../features/public/AboutPage';
import BecomeHostPage from '../features/public/BecomeHostPage';
import ContactPage from '../features/public/ContactPage';
import FaqPage from '../features/public/FaqPage';
import HomePage from '../features/public/HomePage';
import HowItWorksPage from '../features/public/HowItWorksPage';
import FindChargersPage from '../features/search/FindChargersPage';
import NotFoundPage from './NotFoundPage';

export default function AppRoutes() {
  return (
    <Routes>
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
    </Routes>
  );
}
