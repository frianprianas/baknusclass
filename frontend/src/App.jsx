import ErrorBoundary from './components/ErrorBoundary'
import React from 'react'
import { BrowserRouter as Router, Routes, Route, Navigate } from 'react-router-dom'
import Login from './components/Login'
import Dashboard from './components/Dashboard'
import UserManagement from './components/UserManagement'
import CekAkun from './components/CekAkun'
import MasterData from './components/MasterData'
import ExamManagement from './components/ExamManagement'
import ExamScoring from './components/ExamScoring'
import StudentExams from './components/StudentExams'
import SecurityToken from './components/SecurityToken'
import Settings from './components/Settings'
import SubjectManagement from './components/SubjectManagement'
import StudentMaterials from './components/StudentMaterials'
import ForumDiscussion from './components/ForumDiscussion'
import DashboardLayout from './components/DashboardLayout'
import SyncSiswa from './components/SyncSiswa'
import AppVersion from './components/AppVersion'
import SettingKirimNilai from './components/SettingKirimNilai'
import PublicNilaiView from './components/PublicNilaiView'
import RekapNilaiSiswa from './components/RekapNilaiSiswa'

const getTokenAuth = () => {
  const token = localStorage.getItem('token');
  if (!token) return { role: null, isCoAdmin: false };
  try {
    const payload = JSON.parse(atob(token.split('.')[1]));
    const rawRole = String(payload?.role || '').replace(/^ROLE_/, '').toUpperCase();
    if (rawRole === 'CO_ADMIN') {
      return { role: 'GURU', isCoAdmin: true };
    }
    if (rawRole) {
      return { role: rawRole, isCoAdmin: false };
    }
  } catch (e) {
    // fallback if token cannot be decoded
  }
  const user = JSON.parse(localStorage.getItem('user') || '{}');
  return { role: (user.role || '').toUpperCase(), isCoAdmin: Boolean(user.isCoAdmin) };
};

const RoleRoute = ({ allowedRoles, allowCoAdmin = false, children }) => {
  const { role, isCoAdmin } = getTokenAuth();
  if (!role) return <Navigate to="/login" replace />;
  if (allowedRoles.includes(role)) return children;
  if (allowCoAdmin && isCoAdmin) return children;
  return <Navigate to="/dashboard" replace />;
};

function App() {
  React.useEffect(() => {
    const savedTheme = localStorage.getItem('theme') || 'light';
    document.documentElement.setAttribute('data-theme', savedTheme);
  }, []);

  return (
    <ErrorBoundary>
    <Router>
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="/nilai-share/:token" element={<PublicNilaiView />} />
        <Route path="/" element={<Navigate to="/login" replace />} />

        {/* Authenticated Routes with Sidebar Layout */}
        <Route element={<DashboardLayout />}>
          <Route path="/dashboard" element={<Dashboard />} />
          <Route path="/users" element={<RoleRoute allowedRoles={['ADMIN', 'TU']} allowCoAdmin><UserManagement /></RoleRoute>} />
          <Route path="/master-data" element={<RoleRoute allowedRoles={['ADMIN', 'TU']} allowCoAdmin><MasterData /></RoleRoute>} />
          <Route path="/exams" element={<RoleRoute allowedRoles={['ADMIN', 'TU', 'GURU']} allowCoAdmin><ExamManagement /></RoleRoute>} />
          <Route path="/exam-scoring" element={<RoleRoute allowedRoles={['ADMIN', 'TU', 'GURU']} allowCoAdmin><ExamScoring /></RoleRoute>} />
          <Route path="/rekap-nilai-siswa" element={<RoleRoute allowedRoles={['ADMIN', 'TU', 'GURU']} allowCoAdmin><RekapNilaiSiswa /></RoleRoute>} />
          <Route path="/student-exams" element={<RoleRoute allowedRoles={['ADMIN', 'TU', 'GURU', 'SISWA']} allowCoAdmin><StudentExams /></RoleRoute>} />
          <Route path="/security" element={<RoleRoute allowedRoles={['ADMIN', 'TU', 'GURU']} allowCoAdmin><SecurityToken /></RoleRoute>} />
          <Route path="/settings" element={<RoleRoute allowedRoles={['ADMIN']}><Settings /></RoleRoute>} />
          <Route path="/subject-management" element={<RoleRoute allowedRoles={['GURU', 'ADMIN']}><SubjectManagement /></RoleRoute>} />
          <Route path="/student-materi" element={<RoleRoute allowedRoles={['SISWA', 'ADMIN']}><StudentMaterials /></RoleRoute>} />
          <Route path="/forum" element={<RoleRoute allowedRoles={['ADMIN', 'GURU', 'SISWA']} allowCoAdmin><ForumDiscussion /></RoleRoute>} />
          <Route path="/sync-siswa" element={<RoleRoute allowedRoles={['ADMIN', 'TU']} allowCoAdmin><SyncSiswa /></RoleRoute>} />
          <Route path="/cek-akun" element={<RoleRoute allowedRoles={['ADMIN', 'TU']} allowCoAdmin><CekAkun /></RoleRoute>} />
          <Route path="/setting-kirim-nilai" element={<RoleRoute allowedRoles={['ADMIN', 'TU']} allowCoAdmin><SettingKirimNilai /></RoleRoute>} />
          <Route path="/app-version" element={<RoleRoute allowedRoles={['ADMIN', 'TU', 'GURU']} allowCoAdmin><AppVersion /></RoleRoute>} />
        </Route>
      </Routes>
    </Router>
    </ErrorBoundary>
  )
}

export default App
