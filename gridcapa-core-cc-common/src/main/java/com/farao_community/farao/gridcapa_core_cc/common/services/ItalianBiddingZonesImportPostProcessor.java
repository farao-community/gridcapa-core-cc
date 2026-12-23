/*
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.common.services;

import com.google.auto.service.AutoService;
import com.powsybl.commons.report.ReportNode;
import com.powsybl.iidm.network.Network;
import com.powsybl.ucte.converter.UcteImportPostProcessor;
import com.powsybl.ucte.network.UcteCountryCode;
import com.powsybl.ucte.network.UcteException;
import com.powsybl.ucte.network.UcteNetwork;
import com.powsybl.ucte.network.UcteNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * @author Antoine Limouzin {@literal <antoine.limouzin at rte-france.com}
 * @author Vincent Bochet {@literal <vincent.bochet at rte-france.com}
 */
@AutoService(UcteImportPostProcessor.class)
public class ItalianBiddingZonesImportPostProcessor implements UcteImportPostProcessor {
    private static final String COMMENTS_REGEX = "(?<zone>[A-Z_.]+) (?<count>\\d+) Nodes First Node: (?<first>[A-Z0-9_.]+), Last Node: (?<last>[A-Z0-9_.]+)"; // NOSONAR named groups are used but Sonar doesn't see it...
    private static final String ZONE_GROUP = "zone";
    private static final String COUNT_GROUP = "count";
    private static final String FIRST_GROUP = "first";
    private static final String LAST_GROUP = "last";
    private static final String INTERNAL_BIDDING_ZONE_PROPERTY = "internalBiddingZone";
    private static final Pattern BZ_INFO_REGEX = Pattern.compile(COMMENTS_REGEX);
    private static final Logger LOGGER = LoggerFactory.getLogger(ItalianBiddingZonesImportPostProcessor.class);

    public static final String SERVICE_NAME = "add-bidding-zone-info-to-italian-nodes-import-post-processor";

    @Override
    public String getName() {
        return SERVICE_NAME;
    }

    @Override
    public void process(final Network network, final UcteNetwork ucteNetwork, final ReportNode reportNode) {
        final Map<String, BiddingZone> biddingZones = getBiddingZones(ucteNetwork);

        final List<UcteNode> italianNodes = extractItalianNodes(ucteNetwork.getNodes());

        if (italianNodes.isEmpty()) {
            return;
        }

        final Map<String, BiddingZone> biddingZonesByFirstNode = biddingZones.values().stream()
                .collect(Collectors.toMap(BiddingZone::firstNode, Function.identity()));

        BiddingZone currentBiddingZone = Optional.ofNullable(biddingZonesByFirstNode.get(italianNodes.getFirst().getCode().toString()))
                .orElseThrow(() -> new UcteException("Invalid bidding zone grouping"));
        int currentBiddingZoneNodesCount = 0;

        final Network.BusBreakerView buses = network.getBusBreakerView();

        for (final UcteNode italianNode : italianNodes) {
            final String nodeId = italianNode.getCode().toString();
            final BiddingZone nextBiddingZoneOrNull = biddingZonesByFirstNode.get(nodeId);
            if (nextBiddingZoneOrNull != null) {
                currentBiddingZone = nextBiddingZoneOrNull;
                currentBiddingZoneNodesCount = 0;
            }

            final String biddingZoneName = currentBiddingZone.name();
            final int biddingZoneExpectedNodeCount = currentBiddingZone.nodeCount();
            buses.getBus(nodeId).setProperty(INTERNAL_BIDDING_ZONE_PROPERTY, biddingZoneName);
            currentBiddingZoneNodesCount++;

            if (currentBiddingZoneNodesCount > biddingZoneExpectedNodeCount) {
                LOGGER.warn(
                    "Bidding zone {} has reached its expected number of nodes ({}) but the node {} will be added to it anyway",
                    biddingZoneName, biddingZoneExpectedNodeCount, nodeId
                );
            }
        }
    }

    private Map<String, BiddingZone> getBiddingZones(final UcteNetwork ucteNetwork) {
        final Map<String, BiddingZone> biddingZones = new HashMap<>();

        ucteNetwork.getComments().stream().map(BZ_INFO_REGEX::matcher)
                .filter(Matcher::matches)
                .forEach(bzInfo -> {
                    final String zone = bzInfo.group(ZONE_GROUP);
                    final String first = bzInfo.group(FIRST_GROUP);
                    final String last = bzInfo.group(LAST_GROUP);
                    final int count = Integer.parseInt(bzInfo.group(COUNT_GROUP));
                    biddingZones.putIfAbsent(zone, new BiddingZone(zone, first, last, count));
                });

        return biddingZones;
    }

    private List<UcteNode> extractItalianNodes(final Collection<UcteNode> allNodes) {
        return allNodes.stream()
                .filter(ucteNode -> ucteNode.getCode().getUcteCountryCode().equals(UcteCountryCode.IT))
                .toList();
    }

    private record BiddingZone(String name, String firstNode, String lastNode, int nodeCount) {
    }
}
