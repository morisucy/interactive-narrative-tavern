# API接口设计

<cite>
**本文档引用的文件**
- [llmService.ts](file://src/services/llmService.ts)
- [types/index.ts](file://src/types/index.ts)
- [worldConfigs.ts](file://src/worldConfigs.ts)
- [useGameStore.ts](file://src/store/useGameStore.ts)
- [GameplayView.tsx](file://src/components/GameplayView.tsx)
- [CustomWorldUploadView.tsx](file://src/components/CustomWorldUploadView.tsx)
- [CharacterCreationView.tsx](file://src/components/CharacterCreationView.tsx)
</cite>

## 目录
1. [简介](#简介)
2. [项目结构](#项目结构)
3. [核心组件](#核心组件)
4. [架构概览](#架构概览)
5. [详细组件分析](#详细组件分析)
6. [依赖关系分析](#依赖关系分析)
7. [性能考量](#性能考量)
8. [故障排除指南](#故障排除指南)
9. [结论](#结论)

## 简介
本文档详细介绍了交互式叙事塔楼项目中的LLM服务API接口设计。该项目是一个基于React + TypeScript + Vite构建的文字角色扮演游戏，通过大语言模型生成沉浸式的游戏体验。LLM服务层提供了多个核心API，包括开场生成、回合推进、结局生成、天赋扩展和自定义世界解析等功能。

## 项目结构
项目采用模块化架构，核心服务位于`src/services/`目录下，类型定义在`src/types/`目录，游戏状态管理在`src/store/`目录，UI组件在`src/components/`目录。

```mermaid
graph TB
subgraph "服务层"
LLM[llmService.ts<br/>LLM服务API]
end
subgraph "类型定义"
Types[types/index.ts<br/>数据类型]
WorldCfg[worldConfigs.ts<br/>世界配置]
end
subgraph "状态管理"
Store[useGameStore.ts<br/>游戏状态]
end
subgraph "UI组件"
Gameplay[GameplayView.tsx<br/>游戏界面]
CustomWorld[CustomWorldUploadView.tsx<br/>自定义世界]
CharCreate[CharacterCreationView.tsx<br/>角色创建]
end
LLM --> Types
LLM --> WorldCfg
Store --> LLM
Gameplay --> LLM
CustomWorld --> LLM
CharCreate --> WorldCfg
```

**图表来源**
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [types/index.ts:1-95](file://src/types/index.ts#L1-L95)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)

**章节来源**
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [types/index.ts:1-95](file://src/types/index.ts#L1-L95)
- [worldConfigs.ts:1-572](file://src/worldConfigs.ts#L1-L572)

## 核心组件
LLM服务API层包含以下核心组件：

### 主要API函数
1. **generateOpening** - 游戏开场生成
2. **sendToLLM** - 游戏回合推进
3. **generateEnding** - 游戏结局生成
4. **generateMoreTalents** - 天赋扩展生成
5. **parseCustomWorld** - 自定义世界解析

### 数据类型系统
- **ModelConfig** - 模型配置
- **LLMResponsePayload** - LLM响应载荷
- **GameSetup** - 游戏设置
- **CustomWorldConfig** - 自定义世界配置

**章节来源**
- [llmService.ts:46-476](file://src/services/llmService.ts#L46-L476)
- [types/index.ts:5-95](file://src/types/index.ts#L5-L95)

## 架构概览
LLM服务采用统一的请求构建和响应解析模式，支持多种AI提供商（Ollama、DeepSeek、Minimax）。

```mermaid
sequenceDiagram
participant Client as 客户端
participant LLM as LLM服务
participant Provider as AI提供商
participant Parser as 响应解析器
Client->>LLM : 调用API函数
LLM->>LLM : 构建请求体
LLM->>Provider : 发送HTTP请求
Provider-->>LLM : 返回JSON响应
LLM->>Parser : 解析响应内容
Parser-->>LLM : 标准化数据结构
LLM-->>Client : 返回标准化结果
```

**图表来源**
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [llmService.ts:26-28](file://src/services/llmService.ts#L26-L28)

## 详细组件分析

### generateOpening - 开场生成API

#### 接口定义
```typescript
export async function generateOpening(
  setup: GameSetup,
  customWorldConfig: CustomWorldConfig | null,
  modelConfig: ModelConfig
): Promise<LLMResponsePayload | null>
```

#### 参数结构
- **setup**: GameSetup - 游戏角色设置
  - playerName: string - 玩家姓名
  - playerClass: string - 职业
  - playerBio: string - 角色背景
  - worldType: WorldType - 世界类型
  - age/gender/personality/origin: 可选字段
- **customWorldConfig**: CustomWorldConfig | null - 自定义世界配置
- **modelConfig**: ModelConfig - 模型配置

#### 返回值
- **LLMResponsePayload**: 标准化的游戏响应结构
- **null**: 请求失败时返回

#### 调用时机和使用场景
- 游戏初始化时生成开场故事
- 玩家完成角色创建后
- 新游戏开始时

#### 请求体构建逻辑
1. 获取世界配置
2. 构建开场提示词（包含角色信息和世界基调）
3. 设置模型参数（温度、最大令牌数）
4. 根据提供商设置不同参数
5. 发送HTTP请求

#### 响应解析机制
1. 提取响应内容
2. 使用parseLLMResponse进行JSON解析
3. 标准化next_options格式
4. 兼容不同响应格式

**章节来源**
- [llmService.ts:46-123](file://src/services/llmService.ts#L46-L123)
- [types/index.ts:73-82](file://src/types/index.ts#L73-L82)

### sendToLLM - 回合推进API

#### 接口定义
```typescript
export async function sendToLLM(
  setup: GameSetup,
  attributes: DynamicAttribute[],
  talentIds: string[],
  history: ChatMessage[],
  userInput: string,
  modelConfig: ModelConfig,
  customWorldConfig: CustomWorldConfig | null = null
): Promise<LLMResponsePayload | null>
```

#### 参数结构
- **attributes**: DynamicAttribute[] - 动态属性数组
- **talentIds**: string[] - 天赋ID列表
- **history**: ChatMessage[] - 对话历史
- **userInput**: string - 用户输入

#### 调用时机和使用场景
- 玩家做出选择或输入后
- 游戏回合推进
- 故事发展生成

#### 请求体构建逻辑
1. 构建系统提示词（包含角色信息、天赋、属性状态）
2. 构建用户提示词（包含当前状态和历史对话）
3. 组合完整提示词
4. 设置模型参数和令牌限制

#### 响应解析机制
- 使用相同的parseLLMResponse函数
- 标准化所有响应格式

**章节来源**
- [llmService.ts:235-283](file://src/services/llmService.ts#L235-L283)

### generateEnding - 结局生成API

#### 接口定义
```typescript
export async function generateEnding(
  setup: GameSetup,
  attributes: DynamicAttribute[],
  talentIds: string[],
  _history: ChatMessage[],
  modelConfig: ModelConfig,
  customWorldConfig: CustomWorldConfig | null = null
): Promise<{ title: string; comment: string } | null>
```

#### 返回值
- **{ title: string; comment: string }**: 标题和评论对象
- **null**: 请求失败时返回

#### 特殊处理
- 专门的JSON解析逻辑
- 自动回退到默认值
- 更严格的错误处理

**章节来源**
- [llmService.ts:285-349](file://src/services/llmService.ts#L285-L349)

### generateMoreTalents - 天赋扩展API

#### 接口定义
```typescript
export async function generateMoreTalents(
  worldType: WorldType,
  _existingTalents: TalentDef[],
  modelConfig: ModelConfig,
  count: number = 10,
  customWorldConfig: CustomWorldConfig | null = null
): Promise<TalentDef[]>
```

#### 功能特性
- 为指定世界类型生成新天赋
- 支持自定义世界配置
- 返回标准化的TalentDef数组

**章节来源**
- [llmService.ts:351-405](file://src/services/llmService.ts#L351-L405)

### parseCustomWorld - 自定义世界解析API

#### 接口定义
```typescript
export async function parseCustomWorld(
  userText: string,
  modelConfig: ModelConfig
): Promise<CustomWorldConfig | null>
```

#### 输入输出
- **输入**: 用户提供的故事设定文本
- **输出**: 标准化的CustomWorldConfig对象

#### 解析流程
1. 提取世界标题和主题
2. 构建属性体系
3. 生成天赋池
4. 标准化数据结构

**章节来源**
- [llmService.ts:407-475](file://src/services/llmService.ts#L407-L475)

## 依赖关系分析

### 类关系图

```mermaid
classDiagram
class ModelConfig {
+ModelProvider provider
+string modelName
+string apiKey
+string baseUrl
+boolean thinkEnabled
+number thinkLevel
+string narrativeLength
}
class LLMResponsePayload {
+string story_text
+RandomEvent random_event
+Record~string,number~ score_changes
+Record~string,boolean~ breakthrough_flags
+boolean is_dead_end
+NextOption[] next_options
}
class GameSetup {
+string playerName
+string playerClass
+string playerBio
+WorldType worldType
+string age
+string gender
+string personality
+string origin
}
class CustomWorldConfig {
+WorldType id
+string title
+string theme
+Attributes attributes
+TalentDef[] talentPool
}
class LLMService {
+generateOpening()
+sendToLLM()
+generateEnding()
+generateMoreTalents()
+parseCustomWorld()
-buildSystemPrompt()
-buildPrompt()
-parseLLMResponse()
}
LLMService --> ModelConfig : uses
LLMService --> LLMResponsePayload : returns
LLMService --> GameSetup : uses
LLMService --> CustomWorldConfig : creates
```

**图表来源**
- [types/index.ts:5-95](file://src/types/index.ts#L5-L95)
- [llmService.ts:46-476](file://src/services/llmService.ts#L46-L476)

### API调用流程图

```mermaid
flowchart TD
Start([开始]) --> CheckProvider{检查提供商}
CheckProvider --> |Ollama| BuildOllama[构建Ollama请求]
CheckProvider --> |其他| BuildStandard[构建标准请求]
BuildOllama --> SetParams[设置模型参数]
BuildStandard --> SetParams
SetParams --> SendRequest[发送HTTP请求]
SendRequest --> CheckResponse{检查响应状态}
CheckResponse --> |成功| ParseResponse[解析响应]
CheckResponse --> |失败| ReturnNull[返回null]
ParseResponse --> ValidateFormat{验证格式}
ValidateFormat --> |成功| ReturnData[返回数据]
ValidateFormat --> |失败| ReturnNull
ReturnData --> End([结束])
ReturnNull --> End
```

**图表来源**
- [llmService.ts:99-123](file://src/services/llmService.ts#L99-L123)
- [llmService.ts:235-283](file://src/services/llmService.ts#L235-L283)

**章节来源**
- [llmService.ts:11-44](file://src/services/llmService.ts#L11-L44)
- [types/index.ts:1-95](file://src/types/index.ts#L1-L95)

## 性能考量

### 超时管理
- 不同API类型的超时时间不同
- Ollama提供商使用较短超时（12-20秒）
- 远程提供商使用较长超时（35-60秒）

### 请求优化
- 统一的fetchWithTimeout函数
- 基于提供商的参数优化
- 流式响应禁用以确保稳定性

### 内存管理
- 及时清理AbortController
- 合理的JSON解析缓存
- 避免重复的字符串操作

## 故障排除指南

### 常见错误类型
1. **网络超时** - 检查模型配置和网络连接
2. **JSON解析失败** - 验证LLM响应格式
3. **API密钥错误** - 确认认证信息
4. **提供商不支持** - 检查模型名称和配置

### 错误处理策略
- 所有API函数都有try-catch包装
- 失败时返回null或默认值
- 详细的错误日志记录

### 调试建议
1. 检查ModelConfig配置
2. 验证输入参数格式
3. 查看网络请求详情
4. 分析LLM响应内容

**章节来源**
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [llmService.ts:119-122](file://src/services/llmService.ts#L119-L122)

## 结论
LLM服务API设计采用了统一的架构模式，支持多种AI提供商，提供了完整的文字角色扮演游戏功能。通过标准化的数据结构和健壮的错误处理机制，确保了系统的稳定性和可维护性。未来可以在以下方面进一步改进：

1. **API版本管理** - 添加版本号和向后兼容性检查
2. **缓存机制** - 实现响应缓存以提高性能
3. **监控指标** - 添加详细的性能监控和日志记录
4. **测试覆盖** - 增加单元测试和集成测试