import type { DynamicAttribute, GameEvent } from '../types';

export class EventEngine {
  private eventPool: GameEvent[];
  private eventHistory: { eventId: string; round: number }[] = [];
  private cooldowns: Map<string, number> = new Map(); // eventId → 冷却到期回合

  constructor(worldEvents: GameEvent[]) {
    this.eventPool = worldEvents;
  }

  /** 每回合开始时调用，返回触发的事件或 null */
  evaluateEvents(round: number, attributes: DynamicAttribute[]): GameEvent | null {
    const eligible = this.eventPool.filter(e => this.isEligible(e, round, attributes));
    if (eligible.length === 0) return null;
    return this.weightedRandom(eligible);
  }

  /** 应用事件效果到属性 */
  applyEvent(event: GameEvent, attrs: DynamicAttribute[]): DynamicAttribute[] {
    // 记录历史
    this.eventHistory.push({ eventId: event.id, round: this.getCurrentRound() });

    // 设置冷却
    if (event.cooldownRounds) {
      this.cooldowns.set(event.id, this.getCurrentRound() + event.cooldownRounds);
    }

    // 应用属性变化
    if (!event.effects.attrChanges) return attrs;

    return attrs.map(attr => {
      const delta = event.effects.attrChanges?.[attr.id] || 0;
      if (delta === 0) return attr;
      const newValue = Math.max(0, Math.min(10, attr.value + delta));
      return { ...attr, value: newValue };
    });
  }

  /** 获取连锁事件 */
  getChainEvent(event: GameEvent): GameEvent | null {
    if (!event.effects.chainEventId) return null;
    return this.eventPool.find(e => e.id === event.effects.chainEventId) || null;
  }

  /** 重置引擎状态（新游戏时） */
  reset(): void {
    this.eventHistory = [];
    this.cooldowns.clear();
  }

  getHistory() { return this.eventHistory; }

  private currentRound = 0;
  setCurrentRound(round: number) { this.currentRound = round; }
  private getCurrentRound() { return this.currentRound; }

  private isEligible(event: GameEvent, round: number, attrs: DynamicAttribute[]): boolean {
    // 冷却检查
    const cooldownUntil = this.cooldowns.get(event.id);
    if (cooldownUntil && round < cooldownUntil) return false;

    // 回合条件
    const cond = event.conditions;
    if (cond?.minRound && round < cond.minRound) return false;
    if (cond?.maxRound && round > cond.maxRound) return false;

    // 属性条件
    if (cond?.attrBelow) {
      const attr = attrs.find(a => a.id === cond.attrBelow!.id);
      if (!attr || attr.value >= cond.attrBelow.threshold) return false;
    }
    if (cond?.attrAbove) {
      const attr = attrs.find(a => a.id === cond.attrAbove!.id);
      if (!attr || attr.value <= cond.attrAbove.threshold) return false;
    }

    return true;
  }

  private weightedRandom(events: GameEvent[]): GameEvent | null {
    // 按概率加权随机选择
    const totalWeight = events.reduce((sum, e) => sum + e.probability, 0);
    let random = Math.random() * totalWeight;

    for (const event of events) {
      random -= event.probability;
      if (random <= 0) return event;
    }

    return null; // 概率总和可能 < 1，未命中任何事件
  }
}
