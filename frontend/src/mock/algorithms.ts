export interface AlgorithmField {
  key: string;
  label: string;
  type: "number" | "select" | "switch";
  defaultValue: number | string | boolean;
  min?: number;
  max?: number;
  step?: number;
  options?: Array<{ label: string; value: string }>;
}

export interface AlgorithmSchema {
  type: string;
  title: string;
  fields: AlgorithmField[];
}

export const algorithmSchemas: Record<string, AlgorithmSchema> = {
  statistical_filter: {
    type: "statistical_filter",
    title: "统计滤波",
    fields: [
      { key: "meanK", label: "邻域点数", type: "number", min: 3, max: 128, step: 1, defaultValue: 32 },
      { key: "stddev", label: "标准差阈值", type: "number", min: 0.1, max: 5, step: 0.1, defaultValue: 1.0 }
    ]
  },
  voxel_downsample: {
    type: "voxel_downsample",
    title: "体素下采样",
    fields: [
      { key: "leafSize", label: "体素尺寸", type: "number", min: 0.001, max: 2.0, step: 0.001, defaultValue: 0.02 },
      {
        key: "mode",
        label: "采样模式",
        type: "select",
        defaultValue: "centroid",
        options: [
          { label: "质心", value: "centroid" },
          { label: "随机", value: "random" }
        ]
      }
    ]
  },
  radius_filter: {
    type: "radius_filter",
    title: "半径滤波",
    fields: [
      { key: "radius", label: "半径", type: "number", min: 0.01, max: 10, step: 0.01, defaultValue: 0.5 },
      { key: "minNeighbors", label: "最少邻居数", type: "number", min: 1, max: 200, step: 1, defaultValue: 16 }
    ]
  },
  region_growing: {
    type: "region_growing",
    title: "区域生长",
    fields: [
      { key: "smoothThreshold", label: "平滑阈值", type: "number", min: 0, max: 60, step: 1, defaultValue: 15 },
      { key: "curvatureThreshold", label: "曲率阈值", type: "number", min: 0, max: 5, step: 0.1, defaultValue: 1.2 }
    ]
  },
  euclidean_cluster: {
    type: "euclidean_cluster",
    title: "欧氏聚类",
    fields: [
      { key: "tolerance", label: "距离阈值", type: "number", min: 0.001, max: 5, step: 0.001, defaultValue: 0.12 },
      { key: "minSize", label: "最小簇点数", type: "number", min: 10, max: 100000, step: 10, defaultValue: 200 }
    ]
  },
  plane_detect: {
    type: "plane_detect",
    title: "平面检测",
    fields: [
      { key: "distanceThreshold", label: "距离阈值", type: "number", min: 0.001, max: 1, step: 0.001, defaultValue: 0.02 },
      { key: "maxIterations", label: "最大迭代", type: "number", min: 10, max: 5000, step: 10, defaultValue: 1000 }
    ]
  },
  icp_registration: {
    type: "icp_registration",
    title: "ICP精配准",
    fields: [
      { key: "maxIterations", label: "迭代次数", type: "number", min: 10, max: 300, step: 1, defaultValue: 80 },
      { key: "fitnessThreshold", label: "收敛阈值", type: "number", min: 0.0001, max: 1, step: 0.0001, defaultValue: 0.001 }
    ]
  },
  feature_registration: {
    type: "feature_registration",
    title: "特征粗配准",
    fields: [
      { key: "featureRadius", label: "特征半径", type: "number", min: 0.001, max: 10, step: 0.001, defaultValue: 0.2 },
      { key: "useRansac", label: "启用RANSAC", type: "switch", defaultValue: true }
    ]
  },
  global_registration: {
    type: "global_registration",
    title: "全局配准",
    fields: [
      { key: "voxelSize", label: "体素尺寸", type: "number", min: 0.001, max: 1, step: 0.001, defaultValue: 0.08 },
      { key: "maxCorrDistance", label: "最大对应距离", type: "number", min: 0.01, max: 3, step: 0.01, defaultValue: 0.5 }
    ]
  }
};
