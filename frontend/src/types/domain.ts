export type NavigationMode = "orbit" | "pan" | "zoom" | "box";
export type ViewLayoutMode = "single" | "double" | "quad";
export type ShadingMode = "elevation" | "intensity" | "rgb" | "classification" | "scalar";
export type ThemeMode = "dark" | "light";
export type RotationMode = "euler" | "quat";

export interface Vec3 {
  x: number;
  y: number;
  z: number;
}

export interface RecentFile {
  id: string;
  name: string;
  time: string;
  size: number;
  thumbnail?: string;
}

export interface SceneNode {
  id: string;
  label: string;
  type: "root" | "group" | "pointcloud" | "mesh" | "annotation" | "measurement";
  datasetId?: number;
  previewKey?: string | null;
  datasetStatus?: string | null;
  visible: boolean;
  locked?: boolean;
  color?: string;
  pointCount?: number;
  density?: number;
  format?: string;
  memoryUsage?: string;
  render?: {
    pointSize: number;
    opacity: number;
    shadingMode: ShadingMode;
    colorRange: [number, number];
  };
  range?: {
    x: [number, number];
    y: [number, number];
    z: [number, number];
  };
  position?: Vec3;
  rotation?: Vec3;
  rotationMode?: RotationMode;
  scale?: Vec3;
  children?: SceneNode[];
}

export interface TaskItem {
  id: string;
  type: string;
  name: string;
  status: "pending" | "running" | "completed" | "failed";
  progress: number;
  message?: string;
  startedAt: string;
  finishedAt?: string;
}

export interface TimelineLog {
  id: string;
  level: "info" | "warning" | "error";
  timestamp: string;
  message: string;
}
