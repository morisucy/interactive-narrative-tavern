import {
  BadRequestException,
  ForbiddenException,
  Injectable,
  InternalServerErrorException,
  NotFoundException
} from '@nestjs/common';
import {
  Prisma,
  SessionStatus,
  TurnActionType,
  WorldTemplateType,
  WorldVisibility
} from '@prisma/client';
import { LlmService } from '../llm/llm.service';
import { PrismaService } from '../prisma/prisma.service';
import { QuotaService } from '../quota/quota.service';
import { AuditService } from '../audit/audit.service';
import type { CreateSessionDto, SessionAttributeDto } from './dto/create-session.dto';
import type { CreateTurnDto } from './dto/create-turn.dto';
import type { FinalizeSessionDto } from './dto/finalize-session.dto';
import type { GenerateTurnDto } from './dto/generate-turn.dto';

type JsonRecord = Record<string, unknown>;

const WORLD_LABELS: Record<string, string> = {
  fantasy: '古典奇幻',
  cyberpunk: '赛博朋克',
  wasteland: '废土末日',
  scifi: '科幻太空',
  post_apocalyptic: '后启示录',
  urban_fantasy: '都市奇幻',
  steampunk: '蒸汽朋克',
  horror: '恐怖惊悚',
  western: '西部荒原',
  noir: '黑色侦探',
  custom_world: '自定义世界'
};

@Injectable()
export class GameSessionsService {
  constructor(
    private readonly prisma: PrismaService,
    private readonly llmService: LlmService,
    private readonly quotaService: QuotaService,
    private readonly auditService: AuditService
  ) {}

  async assertSessionOwnership(sessionId: string, userId: string) {
    const session = await this.prisma.gameSession.findUnique({
      where: {
        id: sessionId
      },
      select: {
        id: true,
        userId: true
      }
    });

    if (!session) {
      throw new NotFoundException(`Session ${sessionId} not found`);
    }

    if (session.userId !== userId) {
      throw new ForbiddenException('You can only access your own sessions.');
    }
  }

  async listUserSessions(userId: string) {
    if (!userId) {
      throw new BadRequestException('userId is required');
    }

    const sessions = await this.prisma.gameSession.findMany({
      where: { userId },
      include: {
        character: true,
        worldTemplate: true
      },
      orderBy: {
        updatedAt: 'desc'
      }
    });

    return {
      items: sessions.map((session) => ({
        sessionId: session.id,
        characterId: session.characterId,
        characterName: session.character.name,
        playerClass: session.character.className,
        playerBio: session.character.bio,
        age: session.character.age,
        gender: session.character.gender,
        personality: session.character.personality,
        origin: session.character.origin,
        worldName: session.worldTemplate.name,
        worldType:
          session.worldTemplate.type === WorldTemplateType.CUSTOM
            ? 'custom_world'
            : session.worldTemplate.theme,
        updatedAt: session.updatedAt,
        roundCount: session.roundCount,
        isFinished: session.status === SessionStatus.FINISHED,
        finalTitle: session.finalTitle,
        finalComment: session.finalComment,
        pendingEvent: session.pendingEvent,
        pendingOptions: this.toArray(session.pendingOptionsJson),
        currentAttributes: this.toAttributes(session.currentAttributesJson),
        talents: this.toStringArray(session.character.talentsJson),
        customWorldConfig: session.character.worldSnapshotJson
      }))
    };
  }

  async getSession(sessionId: string) {
    const session = await this.prisma.gameSession.findUnique({
      where: { id: sessionId },
      include: {
        character: true,
        worldTemplate: true,
        turns: {
          orderBy: {
            turnNo: 'asc'
          }
        }
      }
    });

    if (!session) {
      throw new NotFoundException(`Session ${sessionId} not found`);
    }

    return this.mapSessionDetail(session);
  }

  async createSession(dto: CreateSessionDto) {
    if (!dto.userId) {
      throw new BadRequestException('userId is required');
    }
    if (!dto.setup?.playerName || !dto.setup?.playerClass || !dto.setup?.worldType) {
      throw new BadRequestException('setup.playerName, setup.playerClass, and setup.worldType are required');
    }

    const user = await this.prisma.user.findUnique({
      where: { id: dto.userId }
    });

    if (!user) {
      throw new NotFoundException(`User ${dto.userId} not found`);
    }

    const worldTemplate = await this.ensureWorldTemplate(dto);
    const attributes = dto.attributes ?? [];
    const talents = dto.talents ?? [];

    const created = await this.prisma.$transaction(async (tx) => {
      const character = await tx.character.create({
        data: {
          userId: dto.userId,
          worldTemplateId: worldTemplate.id,
          name: dto.setup.playerName,
          className: dto.setup.playerClass,
          bio: dto.setup.playerBio || null,
          age: dto.setup.age || null,
          gender: dto.setup.gender || null,
          personality: dto.setup.personality || null,
          origin: dto.setup.origin || null,
          attributesJson: attributes as unknown as object,
          talentsJson: talents as unknown as object,
          worldSnapshotJson: toNullableJson((dto.customWorldConfig || null) as object | null)
        }
      });

      const session = await tx.gameSession.create({
        data: {
          userId: dto.userId,
          characterId: character.id,
          worldTemplateId: worldTemplate.id,
          status: SessionStatus.ACTIVE,
          roundCount: 0,
          currentAttributesJson: attributes as unknown as object,
          pendingOptionsJson: (dto.pendingOptions || []) as unknown as object,
          pendingEvent: dto.pendingEvent || null,
          llmProvider: dto.modelProvider || null,
          llmModelName: dto.modelName || null
        }
      });

      if (dto.storyText) {
        await tx.gameTurn.create({
          data: {
            sessionId: session.id,
            turnNo: 1,
            userActionType: TurnActionType.OPENING,
            storyText: dto.storyText,
            optionsJson: (dto.pendingOptions || []) as unknown as object,
            attributesAfterJson: attributes as unknown as object,
            randomEventJson: { triggered: false, event_desc: dto.pendingEvent || '' }
          }
        });
      }

      return tx.gameSession.findUniqueOrThrow({
        where: { id: session.id },
        include: {
          character: true,
          worldTemplate: true,
          turns: {
            orderBy: { turnNo: 'asc' }
          }
        }
      });
    });

    return this.mapSessionDetail(created);
  }

  async appendTurn(sessionId: string, dto: CreateTurnDto) {
    if (!dto.storyText) {
      throw new BadRequestException('storyText is required');
    }

    const session = await this.prisma.gameSession.findUnique({
      where: { id: sessionId },
      include: {
        turns: {
          orderBy: { turnNo: 'desc' },
          take: 1
        }
      }
    });

    if (!session) {
      throw new NotFoundException(`Session ${sessionId} not found`);
    }

    const nextTurnNo = (session.turns[0]?.turnNo || 0) + 1;
    const nextRoundCount =
      dto.userActionType === 'OPTION' || dto.userActionType === 'FREE_TEXT'
        ? session.roundCount + 1
        : session.roundCount;

    await this.prisma.$transaction(async (tx) => {
      await tx.gameTurn.create({
        data: {
          sessionId,
          turnNo: nextTurnNo,
          userActionType: dto.userActionType as TurnActionType,
          userActionText: dto.userActionText || null,
          storyText: dto.storyText,
          randomEventJson: toNullableJson((dto.randomEvent || null) as object | null),
          scoreChangesJson: toNullableJson((dto.scoreChanges || null) as object | null),
          breakthroughFlagsJson: toNullableJson((dto.breakthroughFlags || null) as object | null),
          optionsJson: (dto.options || []) as unknown as object,
          attributesBeforeJson: toNullableJson((dto.attributesBefore || null) as object | null),
          attributesAfterJson: toNullableJson((dto.attributesAfter || null) as object | null),
          requestTraceId: dto.requestTraceId || null,
          rawLlmResponseJson: toNullableJson((dto.rawLlmResponse || null) as object | null),
          promptVersion: dto.promptVersion || null
        }
      });

      await tx.gameSession.update({
        where: { id: sessionId },
        data: {
          roundCount: nextRoundCount,
          currentAttributesJson: ((dto.attributesAfter || dto.attributesBefore || []) as unknown as object),
          pendingOptionsJson: (dto.options || []) as unknown as object,
          pendingEvent: dto.pendingEvent || null,
          status: dto.userActionType === 'ENDING' ? SessionStatus.FINISHED : SessionStatus.ACTIVE,
          endedAt: dto.userActionType === 'ENDING' ? new Date() : null
        }
      });
    });

    return this.getSession(sessionId);
  }

  async finalizeSession(sessionId: string, dto: FinalizeSessionDto) {
    const existing = await this.prisma.gameSession.findUnique({
      where: { id: sessionId }
    });

    if (!existing) {
      throw new NotFoundException(`Session ${sessionId} not found`);
    }

    await this.prisma.gameSession.update({
      where: { id: sessionId },
      data: {
        status: SessionStatus.FINISHED,
        finalTitle: dto.finalTitle,
        finalComment: dto.finalComment,
        currentAttributesJson: ((dto.currentAttributes || []) as unknown as object),
        endedAt: new Date()
      }
    });

    return this.getSession(sessionId);
  }

  async prepareGenerationContext(sessionId: string, userAction: { type: string; text: string }) {
    if (!userAction.text) {
      throw new BadRequestException('userActionText is required');
    }

    const session = await this.prisma.gameSession.findUnique({
      where: { id: sessionId },
      include: {
        character: true,
        worldTemplate: true,
        turns: {
          orderBy: { turnNo: 'desc' },
          take: 6
        }
      }
    });

    if (!session) {
      throw new NotFoundException(`Session ${sessionId} not found`);
    }

    const recentTurns = [...session.turns].reverse();
    const character = session.character;
    const world = session.worldTemplate;

    // Build system prompt
    const attrsText = this.toAttributes(session.currentAttributesJson)
      .map((a) => `${a.id}=${a.value}`)
      .join(', ');

    const talentsList = this.toStringArray(character.talentsJson).join(', ') || '无';

    const systemPrompt = `你是一个文字 RPG 游戏的叙述者。你正在为玩家续写他/她的冒险故事。

【核心指令】
1. **剧情推进**：基于玩家的最新行动，逻辑严密地描述结果。叙事要有细节描写，分 2-3 个自然段，控制在 250 字左右。
2. **状态感知**：时刻注意属性变化。
3. **随机性**：如果玩家的行为存在风险，请根据其对应的属性值判定成功或失败，并在 random_event 中体现。

<CHARACTER_SHEET>
- 姓名：${character.name}
- 职业：${character.className}
- 世界观：${world.name} - ${world.theme}
- 拥有天赋：${talentsList}
</CHARACTER_SHEET>

<GAME_RULES>
1. 【绝对忠诚设定】：故事的展开、判定必须 100% 依据 <CHARACTER_SHEET>。
2. 【被动天赋生效】：如果玩家当前的危机恰好被其拥有的天赋克制，必须在剧情中主动提及该天赋。
3. 【选项生成强制规则】：返回的 3 个 next_options 中，必须至少有 1 个选项是直接利用玩家当前拥有的某个天赋的，该选项必须以 "[天赋名称]" 作为前缀。
4. 【严禁思考】：禁止输出思考过程（Think），必须直接返回纯净 JSON。
</GAME_RULES>

请严格按照以下 JSON 格式输出：
{
  "story_text": "...",
  "random_event": { "triggered": boolean, "event_desc": "..." },
  "score_changes": { "属性ID": 数值变动 },
  "breakthrough_flags": { "属性ID": boolean },
  "is_dead_end": boolean,
  "next_options": [
    { "text": "选项文本", "impact": { "属性ID": 预计变动 } }
  ]
}`;

    // Build history messages
    const historyMessages: Array<{ role: 'user' | 'assistant'; content: string }> = recentTurns.map((turn) => ({
      role: (turn.userActionType === 'OPTION' || turn.userActionType === 'FREE_TEXT') ? 'user' : 'assistant',
      content: turn.userActionText || turn.storyText
    }));

    const userMessage = `<当前状态>\n${attrsText}\n</当前状态>\n\n玩家行动：${userAction.text}`;

    const messages: Array<{ role: 'system' | 'user' | 'assistant'; content: string }> = [
      { role: 'system', content: systemPrompt },
      ...historyMessages,
      { role: 'user', content: userMessage }
    ];

    const lastTurnNo = session.turns[0]?.turnNo || 0;
    const nextTurnNo = lastTurnNo + 1;
    const currentAttrs = this.toAttributes(session.currentAttributesJson);

    return { session, messages, nextTurnNo, currentAttrs, userId: session.userId };
  }

  async finalizeStreamTurn(params: {
    sessionId: string;
    dto: GenerateTurnDto;
    fullContent: string;
    currentAttrs: SessionAttributeDto[];
    nextTurnNo: number;
    userId: string;
  }) {
    const { sessionId, dto, fullContent, currentAttrs, nextTurnNo, userId } = params;

    const parsed = this.llmService.parseLlmResponse(fullContent);
    if (!parsed) {
      throw new InternalServerErrorException('Failed to parse LLM response');
    }

    const session = await this.prisma.gameSession.findUnique({ where: { id: sessionId } });
    const nextRoundCount = (session?.roundCount ?? 0) + 1;

    const newAttrs = currentAttrs.map((attr) => ({
      ...attr,
      value: attr.value + (parsed.score_changes[attr.id] || 0)
    }));

    const created = await this.prisma.$transaction(async (tx) => {
      const turn = await tx.gameTurn.create({
        data: {
          sessionId,
          turnNo: nextTurnNo,
          userActionType: dto.userActionType as TurnActionType,
          userActionText: dto.userActionText,
          storyText: parsed.story_text,
          randomEventJson: toNullableJson(parsed.random_event as object),
          scoreChangesJson: toNullableJson(parsed.score_changes as object),
          breakthroughFlagsJson: toNullableJson(parsed.breakthrough_flags as object),
          optionsJson: parsed.next_options as unknown as object,
          attributesBeforeJson: toNullableJson(currentAttrs as unknown as object),
          attributesAfterJson: toNullableJson(newAttrs as unknown as object),
          rawLlmResponseJson: toNullableJson({ raw: fullContent } as object)
        }
      });

      await tx.gameSession.update({
        where: { id: sessionId },
        data: {
          roundCount: nextRoundCount,
          currentAttributesJson: newAttrs as unknown as object,
          pendingOptionsJson: parsed.next_options as unknown as object,
          pendingEvent: parsed.random_event.triggered ? parsed.random_event.event_desc : null
        }
      });

      return turn;
    });

    // Update quota usage after successful generation
    await this.quotaService.incrementUsage(userId, 1, 0, 0);

    return {
      id: created.id,
      turnNo: created.turnNo,
      userActionType: created.userActionType,
      userActionText: created.userActionText,
      storyText: created.storyText,
      options: parsed.next_options,
      randomEvent: parsed.random_event,
      scoreChanges: parsed.score_changes,
      breakthroughFlags: parsed.breakthrough_flags,
      attributesBefore: currentAttrs,
      attributesAfter: newAttrs,
      createdAt: created.createdAt
    };
  }

  async generateTurn(sessionId: string, dto: GenerateTurnDto) {
    if (!dto.userActionText) {
      throw new BadRequestException('userActionText is required');
    }

    const { session, messages, nextTurnNo } = await this.prepareGenerationContext(sessionId, {
      type: dto.userActionType,
      text: dto.userActionText
    });

    // Call LLM
    const llmResult = await this.llmService.chatCompletion({
      messages,
      temperature: 1.2,
      max_tokens: 2048,
      sessionId
    });

    // Parse response
    const parsed = this.llmService.parseLlmResponse(llmResult.content);
    if (!parsed) {
      throw new InternalServerErrorException('Failed to parse LLM response');
    }

    // Compute new attributes
    const currentAttrs = this.toAttributes(session.currentAttributesJson);
    const nextRoundCount = session.roundCount + 1;
    const newAttrs = currentAttrs.map((attr) => ({
      ...attr,
      value: attr.value + (parsed.score_changes[attr.id] || 0)
    }));

    // Create turn + update session in transaction
    const created = await this.prisma.$transaction(async (tx) => {
      const turn = await tx.gameTurn.create({
        data: {
          sessionId,
          turnNo: nextTurnNo,
          userActionType: dto.userActionType as TurnActionType,
          userActionText: dto.userActionText,
          storyText: parsed.story_text,
          randomEventJson: toNullableJson(parsed.random_event as object),
          scoreChangesJson: toNullableJson(parsed.score_changes as object),
          breakthroughFlagsJson: toNullableJson(parsed.breakthrough_flags as object),
          optionsJson: parsed.next_options as unknown as object,
          attributesBeforeJson: toNullableJson(currentAttrs as unknown as object),
          attributesAfterJson: toNullableJson(newAttrs as unknown as object),
          rawLlmResponseJson: toNullableJson({ raw: llmResult.content } as object)
        }
      });

      await tx.gameSession.update({
        where: { id: sessionId },
        data: {
          roundCount: nextRoundCount,
          currentAttributesJson: newAttrs as unknown as object,
          pendingOptionsJson: parsed.next_options as unknown as object,
          pendingEvent: parsed.random_event.triggered ? parsed.random_event.event_desc : null
        }
      });

      return turn;
    });

    // Update quota usage after successful generation
    await this.quotaService.incrementUsage(
      session.userId,
      1,
      llmResult.promptTokens ?? 0,
      llmResult.completionTokens ?? 0
    );

    return {
      id: created.id,
      turnNo: created.turnNo,
      userActionType: created.userActionType,
      userActionText: created.userActionText,
      storyText: created.storyText,
      options: parsed.next_options,
      randomEvent: parsed.random_event,
      scoreChanges: parsed.score_changes,
      breakthroughFlags: parsed.breakthrough_flags,
      attributesBefore: currentAttrs,
      attributesAfter: newAttrs,
      llmUsage: {
        promptTokens: llmResult.promptTokens,
        completionTokens: llmResult.completionTokens,
        latencyMs: llmResult.latencyMs
      },
      createdAt: created.createdAt
    };
  }

  async deleteSession(sessionId: string) {
    const existing = await this.prisma.gameSession.findUnique({
      where: { id: sessionId }
    });

    if (!existing) {
      throw new NotFoundException(`Session ${sessionId} not found`);
    }

    await this.prisma.gameSession.delete({
      where: { id: sessionId }
    });

    await this.auditService.log({ action: 'SESSION_DELETE', targetType: 'GameSession', targetId: sessionId, operatorUserId: existing.userId });
    return {
      ok: true,
      sessionId
    };
  }

  private async ensureWorldTemplate(dto: CreateSessionDto) {
    const isCustomWorld = dto.setup.worldType === 'custom_world';
    const worldName = this.resolveWorldName(dto);
    const worldTheme = isCustomWorld ? String(dto.customWorldConfig?.theme || 'custom') : dto.setup.worldType;

    const existing = await this.prisma.worldTemplate.findFirst({
      where: {
        name: worldName,
        type: isCustomWorld ? WorldTemplateType.CUSTOM : WorldTemplateType.PRESET
      }
    });

    if (existing) {
      return existing;
    }

    return this.prisma.worldTemplate.create({
      data: {
        type: isCustomWorld ? WorldTemplateType.CUSTOM : WorldTemplateType.PRESET,
        name: worldName,
        theme: worldTheme,
        sourceText: isCustomWorld ? JSON.stringify(dto.customWorldConfig || {}) : dto.setup.worldType,
        configJson: ((dto.customWorldConfig || { worldType: dto.setup.worldType }) as unknown as object),
        createdById: isCustomWorld ? dto.userId : null,
        status: 'ACTIVE',
        visibility: isCustomWorld ? WorldVisibility.PRIVATE : WorldVisibility.OFFICIAL,
        moderationStatus: 'APPROVED'
      }
    });
  }

  private resolveWorldName(dto: CreateSessionDto) {
    const customTitle = dto.customWorldConfig && typeof dto.customWorldConfig.title === 'string'
      ? dto.customWorldConfig.title
      : null;

    return customTitle || WORLD_LABELS[dto.setup.worldType] || dto.setup.worldType;
  }

  private mapSessionDetail(session: {
    id: string;
    status: SessionStatus;
    roundCount: number;
    currentAttributesJson: unknown;
    pendingOptionsJson: unknown;
    pendingEvent: string | null;
    finalTitle: string | null;
    finalComment: string | null;
    llmProvider: string | null;
    llmModelName: string | null;
    startedAt: Date;
    endedAt: Date | null;
    updatedAt: Date;
    character: {
      id: string;
      name: string;
      className: string;
      bio: string | null;
      age: string | null;
      gender: string | null;
      personality: string | null;
      origin: string | null;
      attributesJson: unknown;
      talentsJson: unknown;
      worldSnapshotJson: unknown;
    };
    worldTemplate: {
      id: string;
      type: WorldTemplateType;
      name: string;
      theme: string;
      configJson: unknown;
    };
    turns: Array<{
      id: string;
      turnNo: number;
      userActionType: TurnActionType;
      userActionText: string | null;
      storyText: string;
      optionsJson: unknown;
      randomEventJson: unknown;
      scoreChangesJson: unknown;
      breakthroughFlagsJson: unknown;
      attributesBeforeJson: unknown;
      attributesAfterJson: unknown;
      createdAt: Date;
    }>;
  }) {
    return {
      sessionId: session.id,
      status: session.status,
      roundCount: session.roundCount,
      currentAttributes: this.toAttributes(session.currentAttributesJson),
      pendingOptions: this.toArray(session.pendingOptionsJson),
      pendingEvent: session.pendingEvent,
      finalTitle: session.finalTitle,
      finalComment: session.finalComment,
      modelProvider: session.llmProvider,
      modelName: session.llmModelName,
      startedAt: session.startedAt,
      endedAt: session.endedAt,
      updatedAt: session.updatedAt,
      character: {
        id: session.character.id,
        name: session.character.name,
        className: session.character.className,
        bio: session.character.bio,
        age: session.character.age,
        gender: session.character.gender,
        personality: session.character.personality,
        origin: session.character.origin,
        attributes: this.toAttributes(session.character.attributesJson),
        talents: this.toStringArray(session.character.talentsJson),
        worldSnapshot: session.character.worldSnapshotJson
      },
      world: {
        id: session.worldTemplate.id,
        type: session.worldTemplate.type,
        name: session.worldTemplate.name,
        theme: session.worldTemplate.theme,
        config: session.worldTemplate.configJson
      },
      turns: session.turns.map((turn) => ({
        id: turn.id,
        turnNo: turn.turnNo,
        userActionType: turn.userActionType,
        userActionText: turn.userActionText,
        storyText: turn.storyText,
        options: this.toArray(turn.optionsJson),
        randomEvent: turn.randomEventJson,
        scoreChanges: turn.scoreChangesJson,
        breakthroughFlags: turn.breakthroughFlagsJson,
        attributesBefore: this.toAttributes(turn.attributesBeforeJson),
        attributesAfter: this.toAttributes(turn.attributesAfterJson),
        createdAt: turn.createdAt
      }))
    };
  }

  private toAttributes(value: unknown): SessionAttributeDto[] {
    return Array.isArray(value) ? (value as SessionAttributeDto[]) : [];
  }

  private toStringArray(value: unknown): string[] {
    return Array.isArray(value) ? (value as string[]) : [];
  }

  private toArray(value: unknown): JsonRecord[] {
    return Array.isArray(value) ? (value as JsonRecord[]) : [];
  }
}

function toNullableJson(value: object | null) {
  return value === null ? Prisma.JsonNull : (value as Prisma.InputJsonValue);
}
