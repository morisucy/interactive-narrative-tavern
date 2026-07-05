import type { AttributeDef } from '../worldConfigs';
import type { DynamicAttribute, EndingConfig, EndingRoute } from '../types';

export const ENDING_CONFIGS: Record<EndingRoute, EndingConfig> = {
  hero: {
    route: 'hero',
    title: '英雄',
    color: 'text-amber-400',
    icon: '⚔️',
    promptHint: '角色以英勇和力量完成了冒险，成为传奇英雄。请生成一个充满荣耀和胜利的结局。',
    description: '以力量与勇气征服命运，你的名字将被世界铭记。'
  },
  shadow: {
    route: 'shadow',
    title: '暗影',
    color: 'text-purple-400',
    icon: '🌑',
    promptHint: '角色在暗影中前行，以巧妙和隐秘完成使命。请生成一个神秘而深邃的结局。',
    description: '在黑暗与隐秘中穿行，以精巧手段完成不可能的使命。'
  },
  sage: {
    route: 'sage',
    title: '智者',
    color: 'text-cyan-400',
    icon: '📖',
    promptHint: '角色以智慧和知识征服了挑战。请生成一个充满启示和觉悟的结局。',
    description: '以智慧与学识洞察真理，世界因你的觉悟而改变。'
  },
  wanderer: {
    route: 'wanderer',
    title: '流浪者',
    color: 'text-green-400',
    icon: '🌿',
    promptHint: '角色走了一条均衡的道路，经历了世间百态。请生成一个自由而洒脱的结局。',
    description: '没有走向任何极端，却在世间百态中找到了属于自己的自由。'
  },
  destroyer: {
    route: 'destroyer',
    title: '超越者',
    color: 'text-red-400',
    icon: '💀',
    promptHint: '角色突破了极限，以压倒性的力量改变了世界的法则。请生成一个震撼且充满力量感的结局。',
    description: '突破凡俗极限，以无可匹敌之力重塑世界的法则。'
  }
};

export function determineEndingRoute(attributes: DynamicAttribute[]): EndingRoute {
  if (attributes.length === 0) return 'wanderer';

  const sorted = [...attributes].sort((a, b) => b.value - a.value);
  const highest = sorted[0];
  const secondHighest = sorted[1];

  if (secondHighest && highest.value - secondHighest.value <= 1) {
    return 'wanderer';
  }

  const idx = attributes.indexOf(highest);
  if (highest.value >= 9 && highest.isBreakthrough) return 'destroyer';

  const routeMap: EndingRoute[] = ['hero', 'sage', 'shadow', 'wanderer'];
  return routeMap[idx % 4] || 'wanderer';
}

export function determineEndingRouteFromDefs(
  attributes: DynamicAttribute[],
  attributeDefs: AttributeDef[]
): EndingRoute {
  const withBreakthrough = attributes.map((attr) => {
    const def = attributeDefs.find((d) => d.id === attr.id);
    const isBreakthrough = def ? attr.value > def.max : attr.isBreakthrough;
    return { ...attr, isBreakthrough };
  });
  return determineEndingRoute(withBreakthrough);
}
