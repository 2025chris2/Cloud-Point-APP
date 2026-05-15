import type { RecentFile, SceneNode, TimelineLog } from "@/types/domain";

export const mockRecentFiles: RecentFile[] = [
  { id: "f1", name: "site_scan_a.e57", time: "2026-02-23 09:12", size: 238_224_991 },
  { id: "f2", name: "bridge_dense.ply", time: "2026-02-22 21:40", size: 654_929_021 },
  { id: "f3", name: "terrain_utm50.las", time: "2026-02-22 18:15", size: 1_129_334_220 },
  { id: "f4", name: "warehouse_color.xyz", time: "2026-02-21 14:28", size: 128_332_998 },
  { id: "f5", name: "pipeline_cluster.pcd", time: "2026-02-20 20:55", size: 96_532_117 },
  { id: "f6", name: "station_lidar.laz", time: "2026-02-20 12:07", size: 552_100_018 },
  { id: "f7", name: "campus_map.e57", time: "2026-02-19 22:49", size: 777_300_402 },
  { id: "f8", name: "road_mesh_mix.ply", time: "2026-02-19 10:31", size: 341_000_032 },
  { id: "f9", name: "tunnel_slice.las", time: "2026-02-18 17:59", size: 489_271_117 },
  { id: "f10", name: "factory_roof.xyz", time: "2026-02-18 08:43", size: 59_019_232 }
];

export const mockSceneTree: SceneNode[] = [
  {
    id: "root-project",
    label: "示例项目",
    type: "root",
    visible: true,
    children: [
      {
        id: "group-pointcloud",
        label: "点云",
        type: "group",
        visible: true,
        children: [
          {
            id: "pc-001",
            label: "site_scan_a.e57",
            type: "pointcloud",
            visible: true,
            color: "#7dd3fc",
            pointCount: 12_340_000,
            density: 22.3,
            format: "E57",
            memoryUsage: "1.62 GB",
            render: {
              pointSize: 1.8,
              opacity: 100,
              shadingMode: "rgb",
              colorRange: [0, 100]
            },
            range: {
              x: [-124.82, 332.17],
              y: [-89.13, 251.73],
              z: [-5.54, 129.44]
            },
            position: { x: 0, y: 0, z: 0 },
            rotation: { x: 0, y: 0, z: 0 },
            scale: { x: 1, y: 1, z: 1 }
          },
          {
            id: "pc-002",
            label: "bridge_dense.ply",
            type: "pointcloud",
            visible: true,
            color: "#a5f3fc",
            pointCount: 123_200_000,
            density: 10.7,
            format: "PLY",
            memoryUsage: "6.37 GB",
            render: {
              pointSize: 1.2,
              opacity: 86,
              shadingMode: "elevation",
              colorRange: [10, 90]
            },
            range: {
              x: [-790.12, 613.02],
              y: [-102.44, 124.59],
              z: [0.02, 97.11]
            },
            position: { x: 12.4, y: 0, z: -3.2 },
            rotation: { x: 0, y: 90, z: 0 },
            scale: { x: 1, y: 1, z: 1 }
          }
        ]
      },
      {
        id: "group-mesh",
        label: "网格",
        type: "group",
        visible: true,
        children: [
          {
            id: "mesh-001",
            label: "section_plane_01",
            type: "mesh",
            visible: true,
            color: "#93c5fd",
            position: { x: 0, y: 0, z: 10 },
            rotation: { x: 0, y: 0, z: 0 },
            scale: { x: 1, y: 1, z: 1 }
          }
        ]
      },
      {
        id: "group-annotation",
        label: "标注",
        type: "group",
        visible: true,
        children: [
          {
            id: "ann-001",
            label: "结构裂缝A",
            type: "annotation",
            visible: true,
            color: "#fca5a5",
            position: { x: 13.4, y: 22.1, z: 5.7 }
          }
        ]
      },
      {
        id: "group-measure",
        label: "测量",
        type: "group",
        visible: true,
        children: [
          {
            id: "mea-001",
            label: "跨度测量#01",
            type: "measurement",
            visible: true,
            color: "#fcd34d",
            position: { x: 0, y: 0, z: 0 }
          }
        ]
      }
    ]
  }
];

export const mockTimelineLogs: TimelineLog[] = [
  { id: "l1", level: "info", timestamp: "2026-02-23 10:33:18", message: "项目已加载：示例项目" },
  { id: "l2", level: "info", timestamp: "2026-02-23 10:34:02", message: "点云 site_scan_a.e57 可见性开启" },
  { id: "l3", level: "warning", timestamp: "2026-02-23 10:35:41", message: "任务 ICP精配准 执行耗时较长" },
  { id: "l4", level: "info", timestamp: "2026-02-23 10:36:16", message: "视角切换到顶视图" },
  { id: "l5", level: "error", timestamp: "2026-02-23 10:37:52", message: "导出失败：目标磁盘空间不足" }
];
