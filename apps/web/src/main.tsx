import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClientProvider } from '@tanstack/react-query'
import './index.css'
import App from './App.tsx'
import { PlayerAuthProvider } from './components/PlayerAuthProvider.tsx'
import { playerQueryClient } from './services/playerQueries.ts'
import { initializeEmailVerificationToken } from './services/emailVerification.ts'

const isEmailVerificationRoute = window.location.pathname === '/verify-email'
if (isEmailVerificationRoute) {
  initializeEmailVerificationToken(window.location, window.history)
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={playerQueryClient}>
      <PlayerAuthProvider restoreEnabled={!isEmailVerificationRoute}>
        <App />
      </PlayerAuthProvider>
    </QueryClientProvider>
  </StrictMode>,
)
