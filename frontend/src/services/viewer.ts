let viewer: any | null = null

export function setViewer(instance: any) {
  viewer = instance
}

export function clearViewer() {
  viewer = null
}

export function hasViewer(): boolean {
  return !!viewer
}

export function getViewer() {
  return viewer
}

export function resetView() {
  if (!viewer) return false
  if (typeof viewer.fitToScreen === 'function') {
    viewer.fitToScreen()
    return true
  }
  return false
}

export function startMeasure() {
  if (!viewer?.measuringTool) return false
  viewer.measuringTool.startInsertion({
    showDistances: true,
    showAngles: true,
    showCoordinates: true,
    showArea: false,
    closed: false,
    maxMarkers: 2
  })
  return true
}

export function startProfile() {
  if (!viewer?.profileTool) return false
  viewer.profileTool.startInsertion({
    width: 1
  })
  return true
}

export function setPointBudget(value: number) {
  if (!viewer) return false
  if (typeof viewer.setPointBudget === 'function') {
    viewer.setPointBudget(value)
    return true
  }
  viewer.pointBudget = value
  return true
}

export function setFov(value: number) {
  if (!viewer) return false
  if (typeof viewer.setFOV === 'function') {
    viewer.setFOV(value)
    return true
  }
  viewer.fov = value
  return true
}

export function toggleEdl(enabled: boolean) {
  if (!viewer) return false
  if (typeof viewer.setEDLEnabled === 'function') {
    viewer.setEDLEnabled(enabled)
    return true
  }
  viewer.useEDL = enabled
  return true
}

export function takeScreenshot(): string | null {
  if (!viewer?.renderer?.domElement) return null
  if (typeof viewer.render === 'function') {
    viewer.render()
  }
  try {
    return viewer.renderer.domElement.toDataURL('image/png')
  } catch {
    return null
  }
}

export function getViewerState() {
  if (!viewer) return null
  const clouds = viewer.scene?.pointclouds || []
  const pointCount = clouds.reduce((sum: number, pc: any) => sum + (pc?.numPoints || 0), 0)
  const budget = typeof viewer.getPointBudget === 'function' ? viewer.getPointBudget() : viewer.pointBudget
  const fov = typeof viewer.getFOV === 'function' ? viewer.getFOV() : viewer.fov
  const edl = typeof viewer.getEDLEnabled === 'function' ? viewer.getEDLEnabled() : viewer.useEDL
  const camera = viewer.scene?.getActiveCamera?.() || viewer.scene?.camera || viewer.camera
  const position = camera?.position
  return {
    pointClouds: clouds.length,
    pointCount,
    budget: typeof budget === 'number' ? Math.round(budget) : null,
    fov: typeof fov === 'number' ? Math.round(fov) : null,
    edl: !!edl,
    camera: position
      ? { x: Number(position.x.toFixed?.(2) ?? position.x), y: Number(position.y.toFixed?.(2) ?? position.y), z: Number(position.z.toFixed?.(2) ?? position.z) }
      : null
  }
}
