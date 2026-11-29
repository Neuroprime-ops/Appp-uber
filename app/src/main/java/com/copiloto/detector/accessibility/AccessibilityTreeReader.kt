package com.copiloto.detector.accessibility

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

data class ExtractedNodeInfo(
    val text: String?,
    val contentDescription: String?,
    val className: String?,
    val viewIdResourceName: String?,
    val isVisibleToUser: Boolean,
    val depth: Int,
    val siblingOrder: Int,
    val groupId: Int
)

data class TreeSnapshot(
    val packageName: String,
    val eventType: Int,
    val eventTypeName: String,
    val receivedAtEpochMs: Long,
    val t0ReceivedNanos: Long,
    val t1ReadStartNanos: Long,
    val t2ReadEndNanos: Long,
    val nodesExamined: Int,
    val truncatedByLimit: Boolean,
    val hadRootWindow: Boolean,
    val hadReadError: Boolean,
    val readErrorMessage: String?,
    val nodeRecords: List<ExtractedNodeInfo>,
    val orderedTexts: List<String>,
    val structureSignature: String,
    val rawTexts: List<String> = emptyList(),
    val rawContentDescriptions: List<String> = emptyList(),
    val availableIdentifiers: List<String> = emptyList()
)

class AccessibilityTreeReader(
    private val maxDepth: Int = AccessibilityConfig.MAX_TREE_DEPTH,
    private val maxNodes: Int = AccessibilityConfig.MAX_NODES_EXAMINED
) {
    private data class QueueItem(
        val node: AccessibilityNodeInfo,
        val depth: Int,
        val siblingOrder: Int,
        val groupId: Int,
        val shouldRecycle: Boolean
    )

    fun readSnapshot(
        rootNode: AccessibilityNodeInfo?,
        fallbackEventTexts: List<String>,
        packageName: String,
        eventType: Int,
        receivedAtEpochMs: Long,
        t0ReceivedNanos: Long,
        nanoClock: () -> Long
    ): TreeSnapshot {
        val roots = if (rootNode != null) listOf(rootNode) else emptyList()
        return readSnapshotFromRoots(
            roots = roots,
            recycleRoots = false,
            fallbackEventTexts = fallbackEventTexts,
            packageName = packageName,
            eventType = eventType,
            receivedAtEpochMs = receivedAtEpochMs,
            t0ReceivedNanos = t0ReceivedNanos,
            nanoClock = nanoClock
        )
    }

    fun readSnapshotFromRoots(
        roots: List<AccessibilityNodeInfo>,
        recycleRoots: Boolean,
        fallbackEventTexts: List<String>,
        packageName: String,
        eventType: Int,
        receivedAtEpochMs: Long,
        t0ReceivedNanos: Long,
        nanoClock: () -> Long
    ): TreeSnapshot {
        val t1Start = nanoClock()
        val eventTypeName = AccessibilityConfig.eventTypeToName(eventType)

        if (roots.isEmpty()) {
            val t2End = nanoClock()
            return TreeSnapshot(
                packageName = packageName,
                eventType = eventType,
                eventTypeName = eventTypeName,
                receivedAtEpochMs = receivedAtEpochMs,
                t0ReceivedNanos = t0ReceivedNanos,
                t1ReadStartNanos = t1Start,
                t2ReadEndNanos = t2End,
                nodesExamined = 0,
                truncatedByLimit = false,
                hadRootWindow = false,
                hadReadError = fallbackEventTexts.isEmpty(),
                readErrorMessage = if (fallbackEventTexts.isEmpty()) "Evento sem raiz acessível" else null,
                nodeRecords = emptyList(),
                orderedTexts = fallbackEventTexts,
                structureSignature = "no-root"
            )
        }

        val nodeRecords = mutableListOf<ExtractedNodeInfo>()
        val orderedTexts = mutableListOf<String>()
        val rawTexts = mutableListOf<String>()
        val rawDescriptions = mutableListOf<String>()
        val availableIdentifiers = mutableListOf<String>()
        val invisibleFallbackTexts = mutableListOf<String>()
        val signatureTokens = mutableListOf<String>()
        val queue = ArrayDeque<QueueItem>()
        var nodesVisited = 0
        var truncated = false
        var readError: String? = null
        var nextGroupId = 0

        roots.forEachIndexed { index, root ->
            queue.addLast(
                QueueItem(
                    node = root,
                    depth = 0,
                    siblingOrder = index,
                    groupId = index,
                    shouldRecycle = recycleRoots
                )
            )
        }
        nextGroupId = roots.size

        try {
            while (queue.isNotEmpty()) {
                if (nodesVisited >= maxNodes) {
                    truncated = true
                    break
                }

                val current = queue.removeFirst()
                val node = current.node
                try {
                    nodesVisited++

                    val rawText = node.text?.toString()?.takeIf { it.isNotBlank() }
                    val rawDesc = node.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                    val cls = node.className?.toString()?.substringAfterLast('.')
                    val viewId = node.viewIdResourceName?.substringAfterLast('/')
                    val visible = node.isVisibleToUser

                    if (rawText != null || rawDesc != null || viewId != null) {
                        nodeRecords.add(
                            ExtractedNodeInfo(
                                text = rawText,
                                contentDescription = rawDesc,
                                className = cls,
                                viewIdResourceName = viewId,
                                isVisibleToUser = visible,
                                depth = current.depth,
                                siblingOrder = current.siblingOrder,
                                groupId = current.groupId
                            )
                        )
                        if (viewId != null) {
                            availableIdentifiers.add("$viewId (${cls ?: "?"}, d=${current.depth}, vis=$visible)")
                        }
                        if (visible) {
                            if (rawText != null) {
                                rawTexts.add(rawText)
                                orderedTexts.add(rawText)
                            }
                            if (rawDesc != null) {
                                rawDescriptions.add(rawDesc)
                                if (rawDesc != rawText && rawDesc.trim().length >= 2) {
                                    orderedTexts.add(rawDesc)
                                }
                            }
                            signatureTokens.add("${current.depth}:${cls ?: "?"}:${viewId ?: ""}")
                        } else {
                            if (rawText != null) {
                                rawTexts.add(rawText)
                                invisibleFallbackTexts.add(rawText)
                            }
                            if (rawDesc != null) {
                                rawDescriptions.add(rawDesc)
                                if (rawDesc != rawText && rawDesc.trim().length >= 2) {
                                    invisibleFallbackTexts.add(rawDesc)
                                }
                            }
                        }
                    }

                    if (current.depth < maxDepth) {
                        val childCount = node.childCount
                        val childGroup = if (childCount > 1) ++nextGroupId else current.groupId
                        for (i in 0 until childCount) {
                            if (nodesVisited + queue.size >= maxNodes) {
                                truncated = true
                                break
                            }
                            val child = try {
                                node.getChild(i)
                            } catch (_: Exception) {
                                null
                            }
                            if (child != null) {
                                queue.addLast(
                                    QueueItem(
                                        node = child,
                                        depth = current.depth + 1,
                                        siblingOrder = i,
                                        groupId = childGroup,
                                        shouldRecycle = true
                                    )
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    readError = e.message ?: "Erro ao ler nó de acessibilidade"
                } finally {
                    if (current.shouldRecycle) {
                        safeRecycle(node)
                    }
                }
            }
        } finally {
            // Drain remaining queued children safely so no node leaks on truncation or exception
            while (queue.isNotEmpty()) {
                val leftover = queue.removeFirst()
                if (leftover.shouldRecycle) {
                    safeRecycle(leftover.node)
                }
            }
        }

        val finalTexts = when {
            orderedTexts.isNotEmpty() -> orderedTexts
            invisibleFallbackTexts.isNotEmpty() -> invisibleFallbackTexts
            else -> fallbackEventTexts
        }
        val t2End = nanoClock()

        return TreeSnapshot(
            packageName = packageName,
            eventType = eventType,
            eventTypeName = eventTypeName,
            receivedAtEpochMs = receivedAtEpochMs,
            t0ReceivedNanos = t0ReceivedNanos,
            t1ReadStartNanos = t1Start,
            t2ReadEndNanos = t2End,
            nodesExamined = nodesVisited,
            truncatedByLimit = truncated,
            hadRootWindow = true,
            hadReadError = readError != null,
            readErrorMessage = readError,
            nodeRecords = nodeRecords,
            orderedTexts = finalTexts,
            structureSignature = signatureTokens.take(24).joinToString("|"),
            rawTexts = if (rawTexts.isNotEmpty()) rawTexts else fallbackEventTexts,
            rawContentDescriptions = rawDescriptions,
            availableIdentifiers = availableIdentifiers.distinct()
        )
    }

    private fun safeRecycle(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                @Suppress("DEPRECATION")
                node.recycle()
            } catch (_: Exception) {
            }
        }
    }
}
