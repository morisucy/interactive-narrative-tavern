import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClientProvider } from '@tanstack/react-query'
import './index.css'
import App from './App.tsx'
import { PlayerAuthProvider } from './components/PlayerAuthProvider.tsx'
import { playerQueryClient } from './services/playerQueries.ts'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={playerQueryClient}>
      <PlayerAuthProvider>
        <App />
      </PlayerAuthProvider>
    </QueryClientProvider>
  </StrictMode>,
)
