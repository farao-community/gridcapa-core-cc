/*
 * Copyright (c) 2023, RTE (http://www.rte-france.com)
 *  This Source Code Form is subject to the terms of the Mozilla Public
 *  License, v. 2.0. If a copy of the MPL was not distributed with this
 *  file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.farao_community.farao.gridcapa_core_cc.app.preprocessing;

import com.farao_community.farao.gridcapa_core_cc.api.exception.CoreCCInternalException;
import com.farao_community.farao.gridcapa_core_cc.api.exception.CoreCCInvalidDataException;
import com.farao_community.farao.gridcapa_core_cc.api.resource.HourlyRaoRequest;
import com.farao_community.farao.gridcapa_core_cc.api.resource.HourlyRaoResult;
import com.farao_community.farao.gridcapa_core_cc.api.resource.InternalCoreCCRequest;
import com.farao_community.farao.gridcapa_core_cc.app.domain.CoreCCTaskParameters;
import com.farao_community.farao.gridcapa_core_cc.app.entities.CgmsAndXmlHeader;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_request.Property;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_request.RequestMessage;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_response.Header;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_response.Reply;
import com.farao_community.farao.gridcapa_core_cc.app.inputs.rao_response.ResponseMessage;
import com.farao_community.farao.gridcapa_core_cc.app.services.FileImporter;
import com.farao_community.farao.gridcapa_core_cc.app.util.CoreNetworkImporterWrapper;
import com.farao_community.farao.gridcapa_core_cc.app.util.NamingRules;
import com.farao_community.farao.minio_adapter.starter.MinioAdapter;
import com.powsybl.iidm.network.Network;
import com.powsybl.openrao.data.crac.api.CracCreationContext;
import com.powsybl.openrao.data.crac.api.RaUsageLimits;
import com.powsybl.openrao.data.crac.api.parameters.CracCreationParameters;
import com.powsybl.openrao.data.crac.io.fbconstraint.parameters.FbConstraintCracCreationParameters;
import com.powsybl.openrao.virtualhubs.VirtualHubsConfiguration;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.Marshaller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.threeten.extra.Interval;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * @author Mohamed BenRejeb {@literal <mohamed.ben-rejeb at rte-france.com>}
 */
@Service
public class CoreCCPreProcessService {
    private static final Logger LOGGER = LoggerFactory.getLogger(CoreCCPreProcessService.class);
    private static final String S_HOURLY_RAO_RESULTS_S = "%s/hourly_rao_results";
    private static final String XIIDM_EXPORT_FORMAT = "XIIDM";
    private static final String XIIDM_EXTENSION = ".xiidm";
    private static final String UCT_EXTENSION = ".uct";
    private static final String JSON_CRAC_PROVIDER = "JSON";
    private static final String MAX_CRA = "Max_cRA";
    private static final String MAX_PST_CRA = "Max_PST_cRA";
    private static final String MAX_TOPO_CRA = "Max_Topo_cRA";
    private static final Pattern PATTERN_RA_USAGE_PARAMS =
            Pattern.compile("(?<propertyType>" + MAX_PST_CRA + "|" + MAX_TOPO_CRA + "|" + MAX_CRA + ")_(?<country>[A-Z]+)$");
    private final Logger businessLogger;
    private final MinioAdapter minioAdapter;
    private final RaoParametersService raoParametersService;
    private final FileImporter fileImporter;
    private static final String GENERAL_ERROR = "Error occurred while trying to import inputs at timestamp: %s. Origin cause : %s";

    public CoreCCPreProcessService(final Logger businessLogger,
                                   final MinioAdapter minioAdapter,
                                   final RaoParametersService raoParametersService,
                                   final FileImporter fileImporter) {
        this.businessLogger = businessLogger;
        this.minioAdapter = minioAdapter;
        this.raoParametersService = raoParametersService;
        this.fileImporter = fileImporter;
    }

    public void initializeTaskFromAutomatedLaunch(final InternalCoreCCRequest coreCCRequest) {
        splitRaoRequest(coreCCRequest);
    }

    /**
     * RaoRequest contains the following data:
     * - timeIntervals, correlation ID used for sanity checks
     * - the list of hourly timestamps for which a RAO needs to be computed. That's why we check if coreCCRequest's timestamp
     * matches one of the list's timestamps.
     * - specific RAO parameters to be overloaded.
     */
    private void splitRaoRequest(final InternalCoreCCRequest coreCCRequest) {
        final String destinationKey = NamingRules.getDestinationKey(coreCCRequest.getTimestamp());
        final String destinationPath = generateResultDestinationPath(destinationKey);
        CoreCCTaskParameters parameters = new CoreCCTaskParameters(coreCCRequest.getParameters());
        logCoreCCParameters(coreCCRequest, parameters);
        final RequestMessage raoRequestMessage = fileImporter.importRaoRequest(coreCCRequest.getRaoRequest());
        coreCCRequest.setTimeInterval(raoRequestMessage.getPayload().getRequestItems().getTimeInterval());
        coreCCRequest.setCorrelationId(raoRequestMessage.getHeader().getCorrelationID());
        final VirtualHubsConfiguration virtualHubsConfiguration = fileImporter.importVirtualHubs(coreCCRequest.getVirtualHub());
        final String raoParametersFileUrl = raoParametersService.uploadJsonRaoParameters(raoRequestMessage, virtualHubsConfiguration, destinationKey);
        final CgmsAndXmlHeader cgmsAndXmlHeader = fileImporter.importCgmsZip(coreCCRequest.getCgm());
        final CgmsAndXmlHeader dcCgmsAndXmlHeader = coreCCRequest.getDcCgm() != null ? fileImporter.importCgmsZip(coreCCRequest.getDcCgm()) : null;
        if (!Interval.parse(raoRequestMessage.getPayload().getRequestItems().getTimeInterval())
                .equals(Interval.parse(cgmsAndXmlHeader.getXmlHeader().getPayload().getResponseItems().getTimeInterval()))) {
            throw new CoreCCInvalidDataException("RaoRequest and CGM header time intervals don't match");
        }

        AtomicReference<HourlyRaoRequest> raoRequest = new AtomicReference<>();
        AtomicReference<HourlyRaoResult> raoResult = new AtomicReference<>();
        final List<Property> raoRequestProperties = raoRequestMessage.getHeader().getProperty();
        // Looping through all raoRequest items. Only item matching coreCCRequest's timestamp will set raoRequest
        raoRequestMessage.getPayload().getRequestItems().getRequestItem().forEach(requestItem -> {
            Instant utcInstant = Interval.parse(requestItem.getTimeInterval()).getStart();
            if (Interval.parse(requestItem.getTimeInterval()).contains(coreCCRequest.getTimestamp().toInstant())) {
                LOGGER.info("CoreCCRequest timestamp : {} matched raoRequest timestamp : {}", coreCCRequest.getTimestamp(), utcInstant);
                sendRaoRequestAcknowledgment(coreCCRequest, NamingRules.getAckDestinationKey(coreCCRequest.getTimestamp()), raoRequestMessage);
                try {
                    final Path cgmPath = resolveCgmPath(dcCgmsAndXmlHeader, utcInstant, cgmsAndXmlHeader, parameters);
                    final Network network = convertNetworkToIidm(cgmPath);
                    final String networkFileUrl = uploadIidmNetwork(destinationKey, cgmPath, network, cgmPath.toFile().getName(), utcInstant);
                    final String jsonCracFileUrl = uploadJsonCrac(raoRequestProperties, coreCCRequest, destinationKey, utcInstant, network, virtualHubsConfiguration);
                    raoRequest.set(new HourlyRaoRequest(minioAdapter, utcInstant.toString(), networkFileUrl, jsonCracFileUrl,
                            coreCCRequest.getRefProg().getUrl(),
                            coreCCRequest.getVirtualHub().getUrl(),
                            coreCCRequest.getGlsk().getUrl(),
                            raoParametersFileUrl, destinationPath));
                } catch (final Exception e) {
                    raoRequest.set(new HourlyRaoRequest(minioAdapter, utcInstant.toString(), null, null, null, null, null, null, destinationPath));
                    final String errorMessage = String.format(GENERAL_ERROR, utcInstant, e.getMessage());
                    LOGGER.error(errorMessage);
                    raoResult.set(new HourlyRaoResult(utcInstant.toString()));
                    raoResult.get().setErrorCode(HourlyRaoResult.ErrorCode.TS_PREPROCESSING_FAILURE);
                    raoResult.get().setErrorMessage(errorMessage);
                    raoResult.get().setStatus(HourlyRaoResult.Status.FAILURE);
                }
            }
        });
        if (Objects.isNull(raoRequest.get())) {
            final String message = "Missing raoRequest";
            raoRequest.set(new HourlyRaoRequest(minioAdapter, null, null, null, null, null, null, null, destinationPath));
            LOGGER.error(message);
            businessLogger.error("Timestamp not included in RAO request for this business date.");
            raoResult.set(new HourlyRaoResult(null));
            raoResult.get().setErrorCode(HourlyRaoResult.ErrorCode.TS_PREPROCESSING_FAILURE);
            raoResult.get().setErrorMessage(message);
            raoResult.get().setStatus(HourlyRaoResult.Status.FAILURE);
        }
        coreCCRequest.setHourlyRaoRequest(raoRequest.get());
        coreCCRequest.setHourlyRaoResult(raoResult.get());
    }

    void logCoreCCParameters(final InternalCoreCCRequest coreCCRequest,
                             final CoreCCTaskParameters parameters) {
        final String loggedParameters = String.format("Core CC task parameters : '%s'", parameters.toJsonString());
        if (coreCCRequest.getParameters().stream().anyMatch(p -> !Objects.equals(p.getValue(), p.getDefaultValue()))) {
            businessLogger.warn(loggedParameters);
        } else {
            businessLogger.info(loggedParameters);
        }
    }

    Path resolveCgmPath(final CgmsAndXmlHeader dcCgmsPaths,
                        final Instant utcInstant,
                        final CgmsAndXmlHeader cgmsAndXmlHeader,
                        final CoreCCTaskParameters parameters) {
        final Path cgmPath;
        if (parameters.isUseDcCgmInput()) {
            if (dcCgmsPaths != null && dcCgmsPaths.getNetworkPath(utcInstant) != null) {
                cgmPath = dcCgmsPaths.getNetworkPath(utcInstant);
            } else {
                businessLogger.warn("DC_CGM not available, using CGM input instead.");
                cgmPath = cgmsAndXmlHeader.getNetworkPath(utcInstant);
            }
        } else {
            cgmPath = cgmsAndXmlHeader.getNetworkPath(utcInstant);
        }
        return cgmPath;
    }

    private String generateResultDestinationPath(final String destinationKey) {
        return String.format(S_HOURLY_RAO_RESULTS_S, destinationKey);
    }

    private Network convertNetworkToIidm(final Path cgmPath) {
        return CoreNetworkImporterWrapper.loadNetwork(cgmPath);
    }

    private String uploadIidmNetwork(final String destinationKey,
                                     final Path cgmPath,
                                     final Network network,
                                     final String cgmFileName,
                                     final Instant utcInstant) {
        final String iidmFileName = cgmFileName.replaceAll("(?i)" + UCT_EXTENSION, XIIDM_EXTENSION);
        final Path iidmTmpPath = Paths.get(cgmPath.toString().replace(cgmFileName, iidmFileName)); //NOSONAR
        network.write(XIIDM_EXPORT_FORMAT, null, iidmTmpPath);
        final String iidmNetworkDestinationPath = String.format(NamingRules.S_INPUTS_NETWORKS_S, destinationKey, NamingRules.UTC_HOURLY_NAME_FORMATTER.format(utcInstant).concat(NamingRules.IIDM_EXTENSION));
        try (FileInputStream iidmNetworkInputStream = new FileInputStream(iidmTmpPath.toString())) { //NOSONAR
            minioAdapter.uploadArtifact(iidmNetworkDestinationPath, iidmNetworkInputStream);
        } catch (Exception e) {
            throw new CoreCCInternalException("IIDM network could not be uploaded to minio", e);
        }
        return iidmNetworkDestinationPath;
    }

    private String uploadJsonCrac(final List<Property> raoRequestProperties,
                                  final InternalCoreCCRequest coreCCRequest,
                                  final String destinationKey,
                                  final Instant utcInstant,
                                  final Network network,
                                  final VirtualHubsConfiguration virtualHubsConfiguration) {
        CracCreationParameters cracCreationParameters = fileImporter.getCimCracCreationParameters();
        // Update Crac Parameters with RaoRequest input parameters
        updateCracCreationParametersFromRequest(raoRequestProperties, cracCreationParameters);
        cracCreationParameters.addExtension(FbConstraintCracCreationParameters.class, new FbConstraintCracCreationParameters());
        final CracCreationContext cracCreationContext = fileImporter.importCrac(
                cracCreationParameters,
                coreCCRequest.getCbcora().getUrl(),
                OffsetDateTime.parse(utcInstant.toString()),
                network,
                virtualHubsConfiguration
        );

        try (ByteArrayOutputStream cracByteArrayOutputStream = new ByteArrayOutputStream()) {
            cracCreationContext.getCrac().write(JSON_CRAC_PROVIDER, cracByteArrayOutputStream);
            final String jsonCracFilePath = String.format(NamingRules.S_INPUTS_CRACS_S, destinationKey, NamingRules.UTC_HOURLY_NAME_FORMATTER.format(utcInstant).concat(NamingRules.JSON_EXTENSION));
            uploadCracJsonToMinio(cracByteArrayOutputStream, jsonCracFilePath);
            return jsonCracFilePath;
        } catch (Exception e) {
            throw new CoreCCInternalException(String.format("Exception occurred while importing CRAC file: %s", coreCCRequest.getCbcora().getFilename()), e);
        }
    }

    /*
     * Add RA usage limits to crac creation parameters from Rao request parameters.
     * Parameters added are Max_cRA, Max_PST_cRA and Max_Topo_cRA. These parameters depend on the TSOs.
     */
    void updateCracCreationParametersFromRequest(final List<Property> raoRequestProperties,
                                                 final CracCreationParameters cracCreationParameters) {
        final Map<String, Integer> maxRaPerTsoRequest = new HashMap<>();
        final Map<String, Integer> maxPstPerTsoRequest = new HashMap<>();
        final Map<String, Integer> maxTopoPerTsoRequest = new HashMap<>();

        raoRequestProperties.forEach(property -> {
            final Matcher matcher = PATTERN_RA_USAGE_PARAMS.matcher(property.getName());
            // Note that not all RaoRequest property parameter are integers, to re-evaluate in case of adding further parameters
            if (matcher.matches()) {
                final Integer parameterValue = Integer.parseInt(property.getValue());
                final String countryName = matcher.group("country");
                switch (matcher.group("propertyType")) {
                    case MAX_PST_CRA -> maxPstPerTsoRequest.put(countryName, parameterValue);
                    case MAX_TOPO_CRA -> maxTopoPerTsoRequest.put(countryName, parameterValue);
                    case MAX_CRA -> maxRaPerTsoRequest.put(countryName, parameterValue);
                }
            }
        });

        final RaUsageLimits raUsageLimits = new RaUsageLimits();
        raUsageLimits.setMaxRaPerTso(maxRaPerTsoRequest);
        raUsageLimits.setMaxPstPerTso(maxPstPerTsoRequest);
        raUsageLimits.setMaxTopoPerTso(maxTopoPerTsoRequest);
        cracCreationParameters.addRaUsageLimitsForInstant("curative", raUsageLimits);
    }

    private void uploadCracJsonToMinio(final ByteArrayOutputStream cracByteArrayOutputStream,
                                       final String jsonCracFilePath) {
        try (InputStream is = new ByteArrayInputStream(cracByteArrayOutputStream.toByteArray())) {
            minioAdapter.uploadArtifact(jsonCracFilePath, is);
        } catch (Exception e) {
            throw new CoreCCInternalException("Crac JSON file could not be uploaded to minio", e);
        }
    }

    private void sendRaoRequestAcknowledgment(final InternalCoreCCRequest coreCCRequest,
                                              final String destinationKey,
                                              final RequestMessage receivedRequestMessage) {
        final ResponseMessage responseMessage = buildRaoRequestAckResponseMessage(coreCCRequest, receivedRequestMessage);
        exportRaoRequestAcknowledgment(responseMessage, coreCCRequest, destinationKey);
    }

    private ResponseMessage buildRaoRequestAckResponseMessage(final InternalCoreCCRequest coreCCRequest,
                                                              final RequestMessage receivedRequestMessage) {
        ResponseMessage responseMessage = new ResponseMessage();
        responseMessage.setHeader(new Header());
        responseMessage.getHeader().setVerb("reply");
        responseMessage.getHeader().setNoun(receivedRequestMessage.getHeader().getNoun());
        responseMessage.getHeader().setRevision(receivedRequestMessage.getHeader().getRevision());
        responseMessage.getHeader().setContext(receivedRequestMessage.getHeader().getContext());
        responseMessage.getHeader().setTimestamp(receivedRequestMessage.getHeader().getTimestamp());
        responseMessage.getHeader().setSource(NamingRules.XML_RESPONSE_GENERATOR_SENDER_ID);
        responseMessage.getHeader().setMessageID(String.format(
                "%s-%s-F302-ACK", NamingRules.XML_RESPONSE_GENERATOR_SENDER_ID,
                DateTimeFormatter.ofPattern("yyyyMMdd").format(coreCCRequest.getTimestamp())
        ));
        responseMessage.getHeader().setCorrelationID(receivedRequestMessage.getHeader().getCorrelationID());
        Reply reply = new Reply();
        reply.setResult("OK");
        responseMessage.setReply(reply);
        return responseMessage;
    }

    private void exportRaoRequestAcknowledgment(final ResponseMessage responseMessage,
                                                final InternalCoreCCRequest coreCCRequest,
                                                final String destinationKey) {
        byte[] xml = marshallMessageAndSetJaxbProperties(responseMessage);

        final String raoRequestAckFileName = NamingRules.generateRaoRequestAckFileName(coreCCRequest);
        final String destinationPath = NamingRules.generateOutputsDestinationPath(destinationKey, raoRequestAckFileName);
        // Only upload ACK if no ACK has been uploaded
        if (minioAdapter.fileExists(destinationPath)) {
            LOGGER.info("ACK has already been uploaded !");
        } else {
            try (InputStream xmlIs = new ByteArrayInputStream(xml)) {
                LOGGER.info("Uploading ACK !");
                minioAdapter.uploadArtifact(destinationPath, xmlIs);
            } catch (IOException e) {
                throw new CoreCCInternalException(
                    String.format("Exception occurred while uploading rao request ACK file of task %s",
                            coreCCRequest.getId()), e
                );
            }
        }
    }

    private byte[] marshallMessageAndSetJaxbProperties(final ResponseMessage responseMessage) {
        try {
            StringWriter stringWriter = new StringWriter();
            final JAXBContext jaxbContext = JAXBContext.newInstance(ResponseMessage.class);
            Marshaller jaxbMarshaller = jaxbContext.createMarshaller();
            jaxbMarshaller.setProperty(Marshaller.JAXB_FORMATTED_OUTPUT, true);
            final String eventMessage = "ResponseMessage";
            final QName qName = new QName(XMLConstants.W3C_XML_SCHEMA_INSTANCE_NS_URI, eventMessage);
            JAXBElement<ResponseMessage> root = new JAXBElement<>(qName, ResponseMessage.class, responseMessage);
            jaxbMarshaller.marshal(root, stringWriter);
            return stringWriter.toString()
                    .replace("xsi:ResponseMessage", "ResponseMessage")
                    .getBytes();
        } catch (Exception e) {
            throw new CoreCCInternalException("Exception occurred during RAO Request ACK export.", e);
        }
    }

}
