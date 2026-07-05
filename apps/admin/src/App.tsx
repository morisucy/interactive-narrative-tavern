import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom'
import LoginGate from './components/LoginGate'
import Layout from './components/Layout'
import Dashboard from './pages/Dashboard'
import Pipelines from './pages/Pipelines'
import Releases from './pages/Releases'
import Deployments from './pages/Deployments'
import Users from './pages/Users'
import Sessions from './pages/Sessions'

export default function App() {
  return (
    <LoginGate>
      <BrowserRouter basename="/admin">
        <Routes>
          <Route element={<Layout />}>
            <Route index element={<Dashboard />} />
            <Route path="pipelines" element={<Pipelines />} />
            <Route path="releases" element={<Releases />} />
            <Route path="deployments" element={<Deployments />} />
            <Route path="users" element={<Users />} />
            <Route path="sessions" element={<Sessions />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </LoginGate>
  )
}
