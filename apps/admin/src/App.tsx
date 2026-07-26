import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import Layout from './components/Layout'
import LoginGate from './components/LoginGate'
import RequirePermission from './components/RequirePermission'
import Accounts from './pages/Accounts'
import AccountMailDeliveries from './pages/AccountMailDeliveries'
import Adventures from './pages/Adventures'
import ReferenceData from './pages/ReferenceData'
import TestConsole from './pages/TestConsole'
import Quota from './pages/Quota'
import ContentGovernance from './pages/ContentGovernance'
import AuditLogs from './pages/AuditLogs'
import AccessControl from './pages/AccessControl'
import QuotaGovernance from './pages/QuotaGovernance'
import GenerationGovernance from './pages/GenerationGovernance'
import Operations from './pages/Operations'

export default function App() {
  return (
    <LoginGate>
      <BrowserRouter basename="/admin">
        <Routes>
          <Route element={<Layout />}>
            <Route index element={<Navigate to="/player-support/accounts" replace />} />
            <Route
              path="player-support/accounts"
              element={<RequirePermission permission="account.read"><Accounts /></RequirePermission>}
            />
            <Route
              path="player-support/accounts/:accountId/sessions"
              element={<RequirePermission permission="account.support.manage"><Accounts diagnostic="sessions" /></RequirePermission>}
            />
            <Route
              path="player-support/accounts/:accountId/features"
              element={<RequirePermission permission="feature.manage"><Accounts diagnostic="features" /></RequirePermission>}
            />
            <Route
              path="player-support/accounts/:accountId/mail-deliveries"
              element={(
                <RequirePermission permission={['account.read', 'account.support.manage']} mode="all">
                  <AccountMailDeliveries />
                </RequirePermission>
              )}
            />
            <Route
              path="reference-data"
              element={<RequirePermission permission="reference.config.read"><ReferenceData /></RequirePermission>}
            />
            <Route
              path="content-governance"
              element={<RequirePermission permission={['world.review.manage', 'world.safety.block']}><ContentGovernance /></RequirePermission>}
            />
            <Route
              path="quota"
              element={<RequirePermission permission="account.read"><Quota /></RequirePermission>}
            />
            <Route
              path="quota-governance"
              element={<RequirePermission permission="quota.plan.read"><QuotaGovernance /></RequirePermission>}
            />
            <Route
              path="generation-governance"
              element={<RequirePermission permission={['generation.config.read', 'provider-route.read', 'generation.attempt.diagnostics.read']}><GenerationGovernance /></RequirePermission>}
            />
            <Route
              path="operations"
              element={<RequirePermission permission="job.diagnostics.read"><Operations /></RequirePermission>}
            />
            <Route
              path="test-console"
              element={<RequirePermission permission="test-console.read"><TestConsole /></RequirePermission>}
            />
            <Route
              path="player-support/adventures"
              element={<RequirePermission permission="adventure.read"><Adventures /></RequirePermission>}
            />
            <Route
              path="player-support/adventures/:adventureId/:diagnostic"
              element={<RequirePermission permission="adventure.read"><Adventures /></RequirePermission>}
            />
            <Route path="accounts" element={<Navigate to="/player-support/accounts" replace />} />
            <Route path="adventures" element={<Navigate to="/player-support/adventures" replace />} />
            <Route
              path="audit-logs"
              element={<RequirePermission permission="audit.read"><AuditLogs /></RequirePermission>}
            />
            <Route
              path="access-control"
              element={<RequirePermission permission="access.role.assign"><AccessControl /></RequirePermission>}
            />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </LoginGate>
  )
}
