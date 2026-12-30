%% Test bridge for EMQX OSS 5.4.1. The ACL controls subscriptions; this
%% publish hook also checks the actual publisher (including last wills).
-module(vls_bus_guard).
-export([start/0, publish/1]).

start() ->
    ok = emqx_hooks:put('message.publish', {?MODULE, publish, []}, 10000),
    Config = emqx:get_config([listeners, ssl, default]),
    emqx_listeners:start_listener(ssl, default, Config#{enable => true}).

publish(Message) ->
    try
        #{topic := Topic, from := Publisher, payload := Body, qos := 1, flags := Flags} =
            emqx_message:to_map(Message),
        false = maps:get(retain, Flags, false),
        [<<"vlstream">>, <<"v2.2">>, <<"dev">>, Device, <<"bus">>] = binary:split(Topic, <<"/">>, [global]),
        {Pairs} = jiffy:decode(Body),
        Envelope = maps:from_list(Pairs),
        true = length(Pairs) =:= map_size(Envelope),
        #{<<"deviceId">> := Device, <<"msgDir">> := Direction, <<"protocolVersion">> := <<"2.2">>,
          <<"subBizType">> := Business} = Envelope,
        true = authorized(Publisher, Device, Direction, Business),
        {ok, Message}
    catch _:_ ->
        {stop, emqx_message:set_header(allow_publish, false, Message)}
    end.

authorized(<<"pro-lab">>, _, <<"platform2dev">>, Business) ->
    not lists:member(Business, [<<"firmwareDeploy">>, <<"state">>, <<"modelReport">>]);
authorized(<<"wvp-lab">>, _, <<"platform2dev">>, Business) ->
    lists:member(Business, [<<"firmwareDeploy">>, <<"state">>, <<"modelReport">>]);
authorized(Device, Device, <<"dev2platform">>, _) ->
    lists:member(Device, [<<"cam-demo-01">>, <<"cam-demo-02">>]);
authorized(_, _, _, _) -> false.
