const PARTICLES = [
  { id: 0, left: '8%', top: '12%', animation: 'pulse 2.4s ease-in-out infinite', animationDelay: '0.2s' },
  { id: 1, left: '16%', top: '34%', animation: 'pulse 3.1s ease-in-out infinite', animationDelay: '0.6s' },
  { id: 2, left: '24%', top: '68%', animation: 'pulse 2.8s ease-in-out infinite', animationDelay: '0.9s' },
  { id: 3, left: '32%', top: '20%', animation: 'pulse 4.2s ease-in-out infinite', animationDelay: '0.4s' },
  { id: 4, left: '41%', top: '56%', animation: 'pulse 2.6s ease-in-out infinite', animationDelay: '1.1s' },
  { id: 5, left: '48%', top: '82%', animation: 'pulse 3.8s ease-in-out infinite', animationDelay: '0.7s' },
  { id: 6, left: '57%', top: '14%', animation: 'pulse 2.9s ease-in-out infinite', animationDelay: '1.3s' },
  { id: 7, left: '63%', top: '42%', animation: 'pulse 3.4s ease-in-out infinite', animationDelay: '0.5s' },
  { id: 8, left: '71%', top: '72%', animation: 'pulse 2.5s ease-in-out infinite', animationDelay: '1.5s' },
  { id: 9, left: '78%', top: '28%', animation: 'pulse 4.1s ease-in-out infinite', animationDelay: '0.8s' },
  { id: 10, left: '84%', top: '62%', animation: 'pulse 2.7s ease-in-out infinite', animationDelay: '0.3s' },
  { id: 11, left: '91%', top: '18%', animation: 'pulse 3.6s ease-in-out infinite', animationDelay: '1.2s' },
  { id: 12, left: '12%', top: '84%', animation: 'pulse 2.3s ease-in-out infinite', animationDelay: '0.1s' },
  { id: 13, left: '27%', top: '48%', animation: 'pulse 3.9s ease-in-out infinite', animationDelay: '1.6s' },
  { id: 14, left: '36%', top: '8%', animation: 'pulse 2.6s ease-in-out infinite', animationDelay: '0.45s' },
  { id: 15, left: '54%', top: '32%', animation: 'pulse 3.3s ease-in-out infinite', animationDelay: '1.0s' },
  { id: 16, left: '67%', top: '88%', animation: 'pulse 2.4s ease-in-out infinite', animationDelay: '0.55s' },
  { id: 17, left: '73%', top: '52%', animation: 'pulse 4.0s ease-in-out infinite', animationDelay: '1.4s' },
  { id: 18, left: '86%', top: '76%', animation: 'pulse 2.8s ease-in-out infinite', animationDelay: '0.25s' },
  { id: 19, left: '94%', top: '40%', animation: 'pulse 3.5s ease-in-out infinite', animationDelay: '1.7s' },
] as const;

export function ParticleBackground() {
  return (
    <div className="fixed inset-0 -z-10 overflow-hidden pointer-events-none">
      {/* 静态星点背景 - 可后续扩展为粒子效果 */}
      <div className="absolute inset-0">
        {PARTICLES.map((particle) => (
          <div
            key={particle.id}
            className="absolute w-1 h-1 rounded-full bg-purple-400/30"
            style={{
              left: particle.left,
              top: particle.top,
              animation: particle.animation,
              animationDelay: particle.animationDelay,
            }}
          />
        ))}
      </div>
    </div>
  );
}
