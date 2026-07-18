import Lottie from 'lottie-react';

interface LottieAnimationProps {
  animationData?: object;
  loop?: boolean;
  autoplay?: boolean;
  height?: string;
  width?: string;
}

// 内置的基础动画数据（简约风格的加载动画）
const defaultLoadingAnimation = {
  v: '5.5.7',
  fr: 30,
  ip: 0,
  op: 60,
  w: 100,
  h: 100,
  nm: 'Loading',
  ddd: 0,
  assets: [],
  layers: [
    {
      ddd: 0,
      ind: 1,
      ty: 4,
      nm: 'Circle',
      sr: 1,
      ks: {
        o: { a: 0, k: 100 },
        r: { a: 1, k: [{ i: { x: [0.5], y: [1] }, o: { x: [0.5], y: [0] }, t: 0, s: [0] }, { t: 60, s: [360] }] },
        p: { a: 0, k: [50, 50, 0] },
        a: { a: 0, k: [0, 0, 0] },
        s: { a: 0, k: [100, 100, 100] }
      },
      ao: 0,
      shapes: [
        {
          ty: 'el',
          d: 1,
          s: { a: 0, k: [40, 40] },
          p: { a: 0, k: [0, 0] },
          nm: 'Ellipse'
        },
        {
          ty: 'st',
          c: { a: 0, k: [0.66, 0.33, 0.97, 1] },
          o: { a: 0, k: 100 },
          w: { a: 0, k: 4 },
          lc: 2,
          lj: 2,
          nm: 'Stroke'
        },
        {
          ty: 'tm',
          s: { a: 0, k: 0 },
          e: { a: 1, k: [{ i: { x: [0.5], y: [1] }, o: { x: [0.5], y: [0] }, t: 0, s: [0] }, { t: 60, s: [75] }] },
          o: { a: 0, k: 0 },
          m: 1,
          nm: 'Trim'
        }
      ],
      ip: 0,
      op: 60,
      st: 0
    }
  ]
};

export function LottieAnimation({
  animationData,
  loop = true,
  autoplay = true,
  height = '100px',
  width = '100px',
}: LottieAnimationProps) {
  return (
    <div style={{ height, width, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
      <Lottie
        animationData={animationData || defaultLoadingAnimation}
        loop={loop}
        autoplay={autoplay}
        style={{ width: '100%', height: '100%' }}
      />
    </div>
  );
}

export function LoadingSpinner({ size = 60 }: { size?: number }) {
  return (
    <div className="relative" style={{ width: size, height: size }}>
      <div className="absolute inset-0 rounded-full border-2 border-purple-500/20" />
      <div
        className="absolute inset-0 rounded-full border-2 border-transparent"
        style={{
          borderTopColor: '#a855f7',
          borderRightColor: '#a855f7',
          animation: 'spin 1s linear infinite',
        }}
      />
      <div
        className="absolute inset-1 rounded-full border-2 border-transparent"
        style={{
          borderBottomColor: '#06b6d4',
          animation: 'spin 0.8s linear infinite reverse',
        }}
      />
    </div>
  );
}