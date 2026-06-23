import { Controller, Get } from '@nestjs/common';
import { PrismaService } from '../prisma/prisma.service';

@Controller('/api/ops-console')
export class OpsConsoleController {
  constructor(private readonly prisma: PrismaService) {}

  @Get('/overview')
  async getOverview() {
    const [totalRuns, runningCount, failedCount, latestRun, totalReleases, latestRelease, totalDeployments, latestDeployment] =
      await Promise.all([
        this.prisma.pipelineRun.count(),
        this.prisma.pipelineRun.count({ where: { status: 'RUNNING' } }),
        this.prisma.pipelineRun.count({ where: { status: 'FAILED' } }),
        this.prisma.pipelineRun.findFirst({ orderBy: { createdAt: 'desc' } }),
        this.prisma.releaseVersion.count(),
        this.prisma.releaseVersion.findFirst({ orderBy: { createdAt: 'desc' } }),
        this.prisma.deploymentRecord.count(),
        this.prisma.deploymentRecord.findFirst({
          orderBy: { createdAt: 'desc' },
          include: { deploymentTarget: true, releaseVersion: true }
        })
      ]);

    return {
      environment: 'local',
      pipelineSummary: {
        totalRuns,
        runningCount,
        failedCount,
        latestStatus: latestRun?.status || null
      },
      releaseSummary: {
        totalReleases,
        latestVersion: latestRelease?.versionCode || null
      },
      deploymentSummary: {
        totalDeployments,
        latestTarget: latestDeployment?.deploymentTarget.name || null,
        latestStatus: latestDeployment?.status || null
      },
      capabilities: {
        oneClickDeploy: true,
        commitHistory: true,
        buildStatus: true,
        buildDuration: true,
        releaseVersions: true,
        deploymentAuditTrail: true,
        rollback: true
      },
      message: 'Ops console placeholder. Back it with deployment tables and Jenkins integration next.'
    };
  }

  @Get('/pipelines')
  async listPipelines() {
    const items = await this.prisma.pipelineRun.findMany({
      orderBy: { createdAt: 'desc' },
      take: 20
    });

    return {
      items,
      fields: [
        'pipelineName',
        'triggerType',
        'gitBranch',
        'gitCommitSha',
        'gitCommitMessage',
        'status',
        'startedAt',
        'finishedAt',
        'durationMs',
        'buildLogUrl'
      ],
      message: 'Pipeline list placeholder. Future source: pipeline_runs table plus Jenkins sync.'
    };
  }

  @Get('/releases')
  async listReleases() {
    const items = await this.prisma.releaseVersion.findMany({
      orderBy: { createdAt: 'desc' },
      take: 20
    });

    return {
      items,
      fields: [
        'versionCode',
        'gitCommitSha',
        'title',
        'releaseNote',
        'createdBy',
        'createdAt'
      ],
      message: 'Release history placeholder. Future source: release_versions table.'
    };
  }

  @Get('/deployments')
  async listDeployments() {
    const items = await this.prisma.deploymentRecord.findMany({
      orderBy: { createdAt: 'desc' },
      take: 20,
      include: {
        releaseVersion: true,
        deploymentTarget: true,
        pipelineRun: true
      }
    });

    return {
      items,
      fields: [
        'releaseVersion',
        'deploymentTarget',
        'status',
        'startedAt',
        'finishedAt',
        'durationMs',
        'rollbackOfId'
      ],
      message: 'Deployment history placeholder. Future source: deployment_records table.'
    };
  }
}
