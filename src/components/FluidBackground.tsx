import React from 'react';

export const FluidBackground: React.FC = () => {
    return (
        <div className="fixed inset-0 w-full h-full -z-10 bg-[#05050a]">
            {/*
        底层渐变
      */}
            <div
                className="absolute inset-0 w-full h-full"
                style={{
                    background: 'linear-gradient(-45deg, #020617, #0a0f1c, #110c24, #000000)',
                    backgroundSize: '400% 400%',
                    animation: 'ambient-gradient 20s ease infinite'
                }}
            />

            {/*
        终极解决方案：硬件级 Dithering（色彩抖动）抗断层遮罩。
        由于 CSS 渲染引擎在输出给显示器时通常会被截断至 8-bit（即便屏幕是 10-bit），
        在极大面积的极暗色系渐变中，必然会出现物理上的色彩断层。
        通过叠加一层极其微弱的静态 SVG 噪点，可以打乱像素矩阵，利用人眼的视觉混合原理（Dithering）彻底消除断层。
        透明度仅 3.5%，不会产生脏乱感，且因为是静态背景图，性能开销为零。
      */}
            <div
                className="absolute inset-0 w-full h-full opacity-[0.035] pointer-events-none mix-blend-overlay"
                style={{
                    backgroundImage: `url("data:image/svg+xml,%3Csvg viewBox='0 0 200 200' xmlns='http://www.w3.org/2000/svg'%3E%3Cfilter id='noiseFilter'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='0.8' numOctaves='3' stitchTiles='stitch'/%3E%3C/filter%3E%3Crect width='100%25' height='100%25' filter='url(%23noiseFilter)'/%3E%3C/svg%3E")`,
                    backgroundRepeat: 'repeat'
                }}
            />

            <style>{`
        @keyframes ambient-gradient {
          0% { background-position: 0% 50%; }
          50% { background-position: 100% 50%; }
          100% { background-position: 0% 50%; }
        }
      `}</style>
        </div>
    );
};
