# LLM提供商支持

<cite>
**本文档引用的文件**
- [llmService.ts](file://src/services/llmService.ts)
- [useGameStore.ts](file://src/store/useGameStore.ts)
- [index.ts](file://src/types/index.ts)
- [worldConfigs.ts](file://src/worldConfigs.ts)
- [SetupView.tsx](file://src/components/SetupView.tsx)
- [GameplayView.tsx](file://src/components/GameplayView.tsx)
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

本项目实现了对三个LLM提供商的统一支持：本地Ollama、云端DeepSeek和Minimax。通过统一的接口设计，用户可以在不同的AI服务之间无缝切换，同时保持一致的游戏体验。本文档将详细介绍每个提供商的技术特点、配置方法、API端点差异以及最佳实践。

## 项目结构

项目采用模块化架构，主要包含以下核心模块：

```mermaid
graph TB
subgraph "前端应用层"
UI[用户界面组件]
Store[状态管理]
end
subgraph "业务逻辑层"
LLM[LLM服务层]
Types[类型定义]
Configs[世界配置]
end
subgraph "外部服务层"
Ollama[本地Ollama]
DeepSeek[云端DeepSeek]
Minimax[云端Minimax]
end
UI --> Store
Store --> LLM
LLM --> Types
LLM --> Configs
LLM --> Ollama
LLM --> DeepSeek
LLM --> Minimax
```

**图表来源**
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)

**章节来源**
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)

## 核心组件

### LLM服务层

LLM服务层是整个系统的核心，负责与不同提供商的API进行交互。它提供了统一的接口来处理游戏中的各种LLM请求。

### 类型系统

系统定义了完整的类型体系来确保类型安全：

- `ModelProvider`: 支持的提供商枚举
- `ModelConfig`: 模型配置接口
- `LLMResponsePayload`: LLM响应数据结构
- `GameSetup`: 游戏设置接口

### 状态管理

使用Zustand进行状态管理，提供持久化的游戏状态存储。

**章节来源**
- [index.ts:1-95](file://src/types/index.ts#L1-L95)
- [useGameStore.ts:22-50](file://src/store/useGameStore.ts#L22-L50)

## 架构概览

系统采用分层架构设计，通过统一的服务层抽象不同提供商的差异：

```mermaid
sequenceDiagram
participant Client as "客户端"
participant Store as "状态管理"
participant Service as "LLM服务"
participant Provider as "LLM提供商"
Client->>Store : 用户选择提供商
Store->>Service : 发送游戏请求
Service->>Service : 构建请求参数
Service->>Provider : 发送API请求
Provider-->>Service : 返回响应
Service->>Service : 解析和验证响应
Service-->>Store : 返回处理结果
Store-->>Client : 更新UI状态
```

**图表来源**
- [llmService.ts:235-283](file://src/services/llmService.ts#L235-L283)
- [useGameStore.ts:203-206](file://src/store/useGameStore.ts#L203-L206)

## 详细组件分析

### Ollama提供商

#### 技术特点
- **本地部署**: 完全在本地运行，无需网络连接
- **隐私保护**: 所有数据处理都在本地完成
- **离线可用**: 不依赖互联网连接
- **资源占用**: 需要本地GPU/CPU资源

#### API配置
- **端点**: `/api/chat`
- **认证**: 无API密钥需求
- **基础URL**: 默认 `/api`
- **请求格式**: 
  - 本地Ollama使用 `options` 参数
  - 支持 `temperature` 和 `num_predict` 配置

#### 性能特征
- **延迟**: 通常较低，取决于本地硬件性能
- **吞吐量**: 受限于本地硬件规格
- **成本**: 0元，完全免费

**章节来源**
- [llmService.ts:90-107](file://src/services/llmService.ts#L90-L107)
- [useGameStore.ts:24-31](file://src/store/useGameStore.ts#L24-L31)

### DeepSeek提供商

#### 技术特点
- **云端服务**: 专业的AI服务提供商
- **高性能**: 企业级基础设施支持
- **稳定性**: 专业运维保障
- **扩展性**: 支持高并发访问

#### API配置
- **端点**: `{baseUrl}/chat/completions`
- **认证**: Bearer Token API密钥
- **基础URL**: 默认 `https://api.deepseek.com`
- **请求格式**:
  - 使用 `max_tokens` 参数限制输出长度
  - 支持 `response_format: json_object` 以获得结构化输出

#### 性能特征
- **延迟**: 中等偏低
- **吞吐量**: 高
- **成本**: 按Token计费

**章节来源**
- [llmService.ts:104-107](file://src/services/llmService.ts#L104-L107)
- [useGameStore.ts:32-40](file://src/store/useGameStore.ts#L32-L40)

### Minimax提供商

#### 技术特点
- **专业服务**: 专注于对话和文本生成
- **优化算法**: 针对对话场景优化
- **稳定输出**: 输出质量相对稳定
- **安全合规**: 符合相关法规要求

#### API配置
- **端点**: `{baseUrl}/chat/completions`
- **认证**: Bearer Token API密钥
- **基础URL**: 默认 `https://api.minimaxi.com/v1`
- **请求格式**:
  - 使用 `max_tokens` 参数
  - 特定的温度参数设置

#### 性能特征
- **延迟**: 相对较高
- **吞吐量**: 中等
- **成本**: 按Token计费

**章节来源**
- [llmService.ts:104-107](file://src/services/llmService.ts#L104-L107)
- [useGameStore.ts:41-49](file://src/store/useGameStore.ts#L41-L49)

### 统一接口设计

系统通过统一的接口抽象不同提供商的差异：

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
class LLMService {
+generateOpening() LLMResponsePayload
+sendToLLM() LLMResponsePayload
+generateEnding() Result
+generateMoreTalents() Talent[]
+parseCustomWorld() CustomWorldConfig
}
class GameStore {
+setModelConfig() void
+getDefaultModelConfig() ModelConfig
+saveCurrentToHistory() void
}
ModelConfig --> LLMService : "配置"
GameStore --> LLMService : "调用"
LLMService --> ModelConfig : "读取"
```

**图表来源**
- [index.ts:5-13](file://src/types/index.ts#L5-L13)
- [llmService.ts:46-123](file://src/services/llmService.ts#L46-L123)
- [useGameStore.ts:203-298](file://src/store/useGameStore.ts#L203-L298)

**章节来源**
- [llmService.ts:46-476](file://src/services/llmService.ts#L46-L476)
- [index.ts:56-69](file://src/types/index.ts#L56-L69)

## 依赖关系分析

系统的关键依赖关系如下：

```mermaid
graph LR
subgraph "类型定义"
T1[ModelConfig]
T2[LLMResponsePayload]
T3[GameSetup]
end
subgraph "服务层"
S1[llmService]
S2[worldConfigs]
end
subgraph "状态管理"
M1[useGameStore]
end
subgraph "UI组件"
C1[SetupView]
C2[GameplayView]
end
T1 --> S1
T2 --> S1
T3 --> S1
S2 --> S1
M1 --> S1
C1 --> M1
C2 --> M1
M1 --> C1
M1 --> C2
```

**图表来源**
- [index.ts:1-95](file://src/types/index.ts#L1-L95)
- [llmService.ts:1-476](file://src/services/llmService.ts#L1-L476)
- [useGameStore.ts:1-305](file://src/store/useGameStore.ts#L1-L305)

**章节来源**
- [worldConfigs.ts:88-488](file://src/worldConfigs.ts#L88-L488)
- [useGameStore.ts:94-305](file://src/store/useGameStore.ts#L94-L305)

## 性能考量

### 请求超时策略

系统为不同提供商和操作类型设置了不同的超时时间：

| 操作类型 | Ollama | DeepSeek | Minimax |
|---------|--------|----------|---------|
| 开场生成 | 12秒 | 45秒 | 45秒 |
| 游戏回合 | 12秒 | 35秒 | 35秒 |
| 结束生成 | 20秒 | 60秒 | 60秒 |
| 天赋生成 | 20秒 | 60秒 | 60秒 |
| 自定义世界 | 20秒 | 60秒 | 60秒 |

### 温度参数优化

不同提供商的温度参数经过专门优化：

- **Ollama**: 1.1（平衡创意和稳定性）
- **DeepSeek**: 1.2（偏向创意输出）
- **Minimax**: 1.0（稳定可靠）

### Token使用优化

系统通过以下方式优化Token使用效率：

1. **智能截断**: 自动移除LLM的思考过程
2. **格式约束**: 强制JSON输出格式
3. **长度控制**: 根据操作类型动态调整输出长度

**章节来源**
- [llmService.ts:11-20](file://src/services/llmService.ts#L11-L20)
- [llmService.ts:253](file://src/services/llmService.ts#L253)
- [llmService.ts:87](file://src/services/llmService.ts#L87)

## 故障排除指南

### 常见问题及解决方案

#### Ollama连接问题
- **症状**: 请求超时或连接失败
- **原因**: Ollama服务未启动或端口冲突
- **解决**: 
  1. 确认Ollama服务正常运行
  2. 检查端口占用情况
  3. 验证模型是否已下载

#### API密钥错误
- **症状**: 401未授权错误
- **原因**: API密钥无效或过期
- **解决**:
  1. 重新生成API密钥
  2. 检查密钥权限设置
  3. 验证网络连接

#### 温度参数过高
- **症状**: 输出过于随机或不连贯
- **解决**: 
  1. 降低温度参数
  2. 调整思维模式设置
  3. 检查模型配置

#### Token限制问题
- **症状**: 请求被拒绝或输出被截断
- **解决**:
  1. 检查账户余额
  2. 调整max_tokens参数
  3. 优化提示词长度

### 调试建议

1. **启用详细日志**: 在开发环境中启用详细的API调用日志
2. **监控响应时间**: 使用浏览器开发者工具监控网络请求
3. **测试不同提供商**: 对比不同提供商的输出质量
4. **检查模型兼容性**: 确保使用的模型支持所需的特性

**章节来源**
- [llmService.ts:30-44](file://src/services/llmService.ts#L30-L44)
- [SetupView.tsx:617-642](file://src/components/SetupView.tsx#L617-L642)

## 结论

本项目成功实现了对三个主流LLM提供商的统一支持，通过精心设计的抽象层和配置系统，为用户提供了灵活、可靠的AI服务选择。每个提供商都有其独特的优势和适用场景：

- **Ollama**: 适合注重隐私和离线使用的用户
- **DeepSeek**: 适合需要高性能和稳定性的生产环境
- **Minimax**: 适合追求稳定输出质量的应用场景

通过合理的配置和优化，用户可以根据具体需求选择最适合的提供商，同时享受一致的游戏体验。系统的模块化设计也为未来支持更多LLM提供商奠定了良好的基础。