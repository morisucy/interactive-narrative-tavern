import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import Layout from './components/Layout'
import LoginGate from './components/LoginGate'
import RequirePermission from './components/RequirePermission'
import Accounts from './pages/Accounts'
import Adventures from './pages/Adventures'

export default function App() {
  return (
    <LoginGate>
      <BrowserRouter basename="/admin">
        <Routes>
          <Route element={<Layout />}>
            <Route index element={<Navigate to="/accounts" replace />} />
            <Route
              path="accounts"
              element={<RequirePermission permission="account.read"><Accounts /></RequirePermission>}
            />
            <Route
              path="adventures"
              element={<RequirePermission permission="adventure.read"><Adventures /></RequirePermission>}
            />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </LoginGate>
  )
}
