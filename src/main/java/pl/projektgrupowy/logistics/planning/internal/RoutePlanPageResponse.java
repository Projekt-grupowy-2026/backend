package pl.projektgrupowy.logistics.planning.internal;

import java.util.List;

record RoutePlanPageResponse(List<RoutePlanResponse> items, int page, int size, long totalItems) {}
